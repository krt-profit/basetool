/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.ParallelPageLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCalculationDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCalculationRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipLoadoutsDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotEntryDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotEntryRequest;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

/**
 * Reads one loadout of a ship and fills the model its page renders from. A slot table or a values
 * panel that cannot be read leaves the rest of the page standing (REQ-FE-036).
 */
@Component
@RequiredArgsConstructor
@Slf4j
class ShipLoadoutPage {

  private final LoadoutBackendClient loadouts;
  private final ParallelPageLoader loader;
  private final LoadoutTable table;
  private final RowValues rowValues;
  private final ValuePanel valuePanel;

  /**
   * Fills the model.
   *
   * @param model receives {@code shipLoadouts}, {@code selected} ({@code null} for the default
   *     loadout), {@code loadoutGone}, {@code selectedActive}, {@code buildVersion}, {@code
   *     resolved}, {@code bands} and {@code valueGroups}, the last three {@code null} when they
   *     could not be read or the loadout rests
   * @param ship the ship's loadouts
   * @param loadoutId the loadout asked for, or {@code null} for the default loadout
   * @param locale the page's language
   */
  void fill(
      @NotNull Model model,
      @NotNull ShipLoadoutsDto ship,
      @Nullable UUID loadoutId,
      @NotNull Locale locale) {
    LoadoutDto selected =
        ship.loadouts().stream()
            .filter(loadout -> loadout.id().equals(loadoutId))
            .findFirst()
            .orElse(null);
    UUID selectedId = selected == null ? null : selected.id();
    LoadoutEquipmentDto equipment =
        selectedId == null
            ? null
            : SectionFallback.load(
                log, "loadout-equipment", () -> loadouts.equipment(selectedId), null);
    model.addAttribute("shipLoadouts", ship);
    model.addAttribute("selected", selected);
    model.addAttribute("loadoutGone", loadoutId != null && selected == null);
    model.addAttribute("selectedActive", Objects.equals(selectedId, ship.active().loadoutId()));
    model.addAttribute("buildVersion", equipment == null ? null : equipment.buildVersion());
    if (selected == null || equipment != null) {
      fillSlots(model, ship, equipment, locale);
    }
  }

  private void fillSlots(
      @NotNull Model model,
      @NotNull ShipLoadoutsDto ship,
      @Nullable LoadoutEquipmentDto equipment,
      @NotNull Locale locale) {
    UUID shipId = ship.shipId();
    List<SlotEntryRequest> entries =
        equipment == null
            ? List.of()
            : equipment.entries().stream().map(ShipLoadoutPage::request).toList();
    LoadoutPreviewRequest preview =
        equipment == null
            ? new LoadoutPreviewRequest(entries, null, List.of())
            : new LoadoutPreviewRequest(entries, equipment.paintItemId(), equipment.assignments());
    CompletableFuture<LoadoutPreviewDto> slots =
        loader.loadAsync(() ->
            SectionFallback.load(
                log, "loadout-slots", () -> loadouts.preview(shipId, preview), null));
    CompletableFuture<LoadoutCalculationDto> calculation =
        ship.carriesLoadouts()
            ? loader.loadAsync(() ->
                SectionFallback.load(
                    log,
                    "loadout-values",
                    () -> loadouts.calculate(shipId, new LoadoutCalculationRequest(entries)),
                    null))
            : CompletableFuture.completedFuture(null);
    LoadoutPreviewDto resolved = slots.join();
    LoadoutCalculationDto calculated = calculation.join();
    LoadoutValuesDto values = calculated == null ? null : calculated.values();
    model.addAttribute("resolved", resolved);
    model.addAttribute(
        "bands",
        resolved == null
            ? null
            : table.bands(resolved.slots(), rowValues.bySlot(values, locale), locale));
    model.addAttribute("valueGroups", values == null ? null : valuePanel.groups(values, locale));
  }

  private static @NotNull SlotEntryRequest request(@NotNull SlotEntryDto entry) {
    return new SlotEntryRequest(
        entry.slot(),
        entry.itemId(),
        entry.acquisition(),
        entry.blueprintGuid(),
        entry.qualities());
  }
}
