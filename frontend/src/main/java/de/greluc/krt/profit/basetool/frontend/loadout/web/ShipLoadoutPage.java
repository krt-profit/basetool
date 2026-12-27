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
import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutNoteBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.BasisChoice;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ChangedElsewhere;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ComparableLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutBand;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCalculationDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCalculationRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDraft;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDraftBar;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNotesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.NoteBoard;
import de.greluc.krt.profit.basetool.frontend.loadout.model.RowValue;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipLoadoutsDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPartDto;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads one loadout of a ship and fills the model its page renders from. A slot table or a values
 * panel that cannot be read leaves the rest of the page standing (REQ-FE-036).
 */
@Component
@RequiredArgsConstructor
@Slf4j
class ShipLoadoutPage {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  private final LoadoutBackendClient loadouts;
  private final LoadoutNoteBackendClient notes;
  private final ParallelPageLoader loader;
  private final LoadoutTable table;
  private final RowValues rowValues;
  private final ValuePanel valuePanel;
  private final LoadoutComparisons comparisons;
  private final ChangesElsewhere changesElsewhere;

  /**
   * Fills the model.
   *
   * @param model receives {@code shipLoadouts}, {@code selected} ({@code null} for the default
   *     loadout), {@code loadoutGone}, {@code selectedActive}, {@code buildVersion}, and what
   *     {@link #fillDraft} fills, with {@code draftBar} {@code null} for a loadout that cannot be
   *     edited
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
    model.addAttribute("selectedId", selectedId);
    model.addAttribute("selectedActive", Objects.equals(selectedId, ship.active().loadoutId()));
    model.addAttribute("buildVersion", equipment == null ? null : equipment.buildVersion());
    if (selected == null || equipment != null) {
      LoadoutDraft draft = equipment == null ? null : LoadoutDrafts.of(equipment);
      boolean editable = draft != null && ship.carriesLoadouts();
      model.addAttribute("draftBar", editable ? bar(draft, List.of()) : null);
      fillSlots(
          model,
          ship.shipId(),
          draft == null ? new LoadoutPreviewRequest(List.of(), null, List.of()) : draft.current(),
          new Reads(
              ship.carriesLoadouts(), editable, selectedId, editable ? BasisChoice.PRESET : null),
          locale);
    }
  }

  /**
   * Fills the part of the model an edit changes.
   *
   * @param model receives {@code selectedId}, {@code draftBar}, {@code resolved}, {@code bands},
   *     {@code provenance}, {@code noteBoard}, {@code moveTargets}, {@code values}, {@code
   *     comparison} and {@code paints}; what could not be read is {@code null}
   * @param shipId the ship
   * @param loadoutId the loadout
   * @param edited the draft and the parts its last edit left without a slot
   * @param basis what the values are compared with, or {@code null} for no comparison
   * @param locale the page's language
   */
  void fillDraft(
      @NotNull Model model,
      @NotNull UUID shipId,
      @NotNull UUID loadoutId,
      @NotNull LoadoutDrafts.Edited edited,
      @Nullable BasisChoice basis,
      @NotNull Locale locale) {
    List<String> dropped =
        edited.dropped().stream()
            .map(SlotPartDto::part)
            .filter(Objects::nonNull)
            .map(part -> part.displayName(locale))
            .distinct()
            .toList();
    model.addAttribute("selectedId", loadoutId);
    model.addAttribute("draftBar", bar(edited.draft(), dropped));
    fillSlots(
        model, shipId, edited.draft().current(), new Reads(true, true, loadoutId, basis), locale);
  }

  /**
   * Names what another page saved since a draft started.
   *
   * @param shipId the ship
   * @param draft the draft
   * @param newer what the loadout sets at present
   * @param locale the page's language
   * @return the differences
   */
  @NotNull
  ChangedElsewhere changedElsewhere(
      @NotNull UUID shipId,
      @NotNull LoadoutDraft draft,
      @NotNull LoadoutEquipmentDto newer,
      @NotNull Locale locale) {
    LoadoutPreviewRequest now = LoadoutDrafts.of(newer).saved();
    return changesElsewhere.between(draft.saved(), now, resolve(shipId, now), locale);
  }

  private static @NotNull LoadoutDraftBar bar(
      @NotNull LoadoutDraft draft, @NotNull List<String> dropped) {
    return new LoadoutDraftBar(
        MAPPER.writeValueAsString(draft),
        EquipmentChanges.between(draft.saved(), draft.current()).count(),
        dropped);
  }

  /**
   * What the slot table needs beside the slots.
   *
   * @param values whether the ship has values to compute
   * @param editable whether the member can choose a paint and a comparison
   * @param loadoutId the loadout, or {@code null} for the default loadout
   * @param basis what the values are compared with, or {@code null} for no comparison
   */
  private record Reads(
      boolean values, boolean editable, @Nullable UUID loadoutId, @Nullable BasisChoice basis) {}

  private void fillSlots(
      @NotNull Model model,
      @NotNull UUID shipId,
      @NotNull LoadoutPreviewRequest state,
      @NotNull Reads reads,
      @NotNull Locale locale) {
    CompletableFuture<LoadoutPreviewDto> slots = loader.loadAsync(() -> resolve(shipId, state));
    CompletableFuture<LoadoutCalculationDto> calculation =
        reads.values()
            ? loader.loadAsync(() ->
                SectionFallback.load(
                    log,
                    "loadout-values",
                    () ->
                        loadouts.calculate(
                            shipId,
                            new LoadoutCalculationRequest(state.entries(), state.assignments())),
                    null))
            : CompletableFuture.completedFuture(null);
    CompletableFuture<List<LoadoutPartDto>> paints =
        reads.editable()
            ? loader.loadAsync(() ->
                SectionFallback.load(log, "loadout-paints", () -> loadouts.paints(shipId), null))
            : CompletableFuture.completedFuture(null);
    CompletableFuture<LoadoutNotesDto> written =
        reads.loadoutId() == null
            ? CompletableFuture.completedFuture(null)
            : loader.loadAsync(() ->
                SectionFallback.load(
                    log, "loadout-notes", () -> notes.notes(reads.loadoutId()), null));
    CompletableFuture<List<ComparableLoadoutDto>> stored =
        reads.editable()
            ? loader.loadAsync(() -> comparisons.stored(shipId))
            : CompletableFuture.completedFuture(List.of());
    CompletableFuture<LoadoutValuesDto> basis =
        loader.loadAsync(() -> comparisons.values(shipId, reads.basis(), state));
    model.addAttribute("paints", paints.join());
    LoadoutPreviewDto resolved = slots.join();
    LoadoutCalculationDto calculated = calculation.join();
    LoadoutValuesDto values = calculated == null ? null : calculated.values();
    model.addAttribute("resolved", resolved);
    List<LoadoutBand> bands =
        fillRows(model, resolved, rowValues.bySlot(values, locale), written.join(), locale);
    model.addAttribute("provenance", resolved == null ? null : ProvenancePanels.of(resolved));
    LoadoutValuesDto compared = basis.join();
    Map<String, String> names = bands == null ? Map.of() : SlotTrails.byPath(bands);
    model.addAttribute(
        "values", calculated == null ? null : valuePanel.of(calculated, compared, names, locale));
    model.addAttribute(
        "comparison",
        reads.editable() && reads.loadoutId() != null
            ? comparisons.panel(
                stored.join(), reads.loadoutId(), shipId, reads.basis(), compared, locale)
            : null);
  }

  private @Nullable List<LoadoutBand> fillRows(
      @NotNull Model model,
      @Nullable LoadoutPreviewDto resolved,
      @NotNull Map<String, List<RowValue>> values,
      @Nullable LoadoutNotesDto written,
      @NotNull Locale locale) {
    NoteBoard board =
        resolved == null || written == null ? null : NoteBoards.of(written, resolved.slots());
    Set<String> noted = board == null ? Set.of() : board.bySlot().keySet();
    List<LoadoutBand> bands =
        resolved == null ? null : table.bands(resolved.slots(), values, noted, locale);
    model.addAttribute("noteBoard", board);
    model.addAttribute("bands", bands);
    model.addAttribute("moveTargets", bands == null ? null : MoveTargets.of(bands, noted, locale));
    return bands;
  }

  private @Nullable LoadoutPreviewDto resolve(
      @NotNull UUID shipId, @NotNull LoadoutPreviewRequest state) {
    return SectionFallback.load(log, "loadout-slots", () -> loadouts.preview(shipId, state), null);
  }
}
