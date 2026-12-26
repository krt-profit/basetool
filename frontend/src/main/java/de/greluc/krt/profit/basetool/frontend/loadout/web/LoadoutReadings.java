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

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutBand;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutReading;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartValueLine;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ReadableLoadout;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedSlotDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedCalculationDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotQualityDto;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

/** Fills what the slot table reads for someone who cannot edit the loadout (REQ-LOADOUT-035). */
@Component
@RequiredArgsConstructor
class LoadoutReadings {

  private final LoadoutTable table;
  private final RowValues rowValues;
  private final PartDetails partDetails;
  private final ValuePanel valuePanel;

  /**
   * Fills the model for a loadout that is compared with the default one.
   *
   * @param model receives {@code resolved}, {@code bands}, {@code values} and {@code reading}
   * @param loadout the loadout
   * @param locale the page's language
   */
  void fill(@NotNull Model model, @NotNull ReadableLoadout loadout, @NotNull Locale locale) {
    SharedCalculationDto calculation = loadout.calculation();
    fill(model, loadout, calculation == null ? null : calculation.standard(), locale);
  }

  /**
   * Fills the model.
   *
   * @param model receives {@code resolved}, {@code bands}, {@code values} and {@code reading}
   * @param loadout the loadout
   * @param basis the values it is compared with, or {@code null} for no comparison
   * @param locale the page's language
   */
  void fill(
      @NotNull Model model,
      @NotNull ReadableLoadout loadout,
      @Nullable LoadoutValuesDto basis,
      @NotNull Locale locale) {
    List<ResolvedSlotDto> slots = loadout.resolvedSlots();
    SharedCalculationDto calculation = loadout.calculation();
    LoadoutValuesDto values = calculation == null ? null : calculation.values();
    List<LoadoutBand> bands =
        table.bands(slots, rowValues.bySlot(values, locale), Set.of(), locale);
    model.addAttribute("resolved", loadout);
    model.addAttribute("bands", bands);
    model.addAttribute(
        "values",
        calculation == null
            ? null
            : valuePanel.of(calculation, basis, SlotTrails.byPath(bands), locale));
    model.addAttribute(
        "reading",
        new LoadoutReading(
            partValues(values, locale),
            loadout.qualities().stream().collect(Collectors.groupingBy(SlotQualityDto::slot)),
            deviating(slots)));
  }

  private @NotNull Map<String, List<PartValueLine>> partValues(
      @Nullable LoadoutValuesDto values, @NotNull Locale locale) {
    return values == null ? Map.of() : partDetails.bySlot(values, locale);
  }

  private static @NotNull @Unmodifiable Set<String> deviating(
      @NotNull List<ResolvedSlotDto> slots) {
    Map<String, String> above = new HashMap<>();
    Set<String> deviating = new HashSet<>();
    for (ResolvedSlotDto slot : slots) {
      above.put(slot.path(), slot.parentPath());
      if (slot.deviates()) {
        String path = slot.path();
        while (path != null && deviating.add(path)) {
          path = above.get(path);
        }
      }
    }
    return Set.copyOf(deviating);
  }
}
