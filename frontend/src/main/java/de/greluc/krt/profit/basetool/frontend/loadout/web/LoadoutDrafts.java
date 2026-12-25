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

import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDraft;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEdit;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSwapDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSwapRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotEntryDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotEntryRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPartDto;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Changes the draft the editor holds; nothing is stored (REQ-LOADOUT-028, REQ-LOADOUT-032). */
@Component
@RequiredArgsConstructor
class LoadoutDrafts {

  private static final char PATH_SEPARATOR = '/';

  private final LoadoutBackendClient loadouts;

  /**
   * What an edit made of a draft.
   *
   * @param draft the draft after the edit
   * @param dropped the parts below the slot that are gone with the edit (REQ-LOADOUT-006)
   */
  record Edited(@NotNull LoadoutDraft draft, @NotNull @Unmodifiable List<SlotPartDto> dropped) {}

  /**
   * Starts a draft on the saved state.
   *
   * @param equipment what the loadout sets
   * @return a draft without a change
   */
  static @NotNull LoadoutDraft of(@NotNull LoadoutEquipmentDto equipment) {
    LoadoutPreviewRequest saved =
        new LoadoutPreviewRequest(
            requests(equipment.entries()), equipment.paintItemId(), equipment.assignments());
    return new LoadoutDraft(equipment.equipmentVersion(), saved, saved);
  }

  /**
   * Puts the changes of a draft on a newer saved state; where both changed a slot, the draft wins.
   *
   * @param draft the draft
   * @param newer what the loadout sets at present
   * @return the draft on the newer state
   */
  static @NotNull LoadoutDraft rebase(
      @NotNull LoadoutDraft draft, @NotNull LoadoutEquipmentDto newer) {
    LoadoutDraft fresh = of(newer);
    return fresh.with(
        EquipmentChanges.between(draft.saved(), draft.current()).applyTo(fresh.saved()));
  }

  /**
   * Makes one edit.
   *
   * @param loadoutId the loadout
   * @param draft the draft
   * @param edit the edit
   * @return the draft with the edit and the parts that are gone with it
   * @throws ResponseStatusException with 400 for an edit without the slot or part it needs
   */
  @NotNull
  Edited edit(@NotNull UUID loadoutId, @NotNull LoadoutDraft draft, @NotNull LoadoutEdit edit) {
    LoadoutPreviewRequest current = draft.current();
    return switch (edit.kind()) {
      case MOUNT -> swap(loadoutId, draft, slotOf(edit), required(edit.itemId()));
      case EMPTY -> swap(loadoutId, draft, slotOf(edit), null);
      case RESET -> kept(draft.with(reset(current, EquipmentChanges.key(slotOf(edit)))));
      case ASSIGN -> kept(draft.with(assigned(current, slotOf(edit), edit)));
      case PAINT ->
          kept(
              draft.with(
                  new LoadoutPreviewRequest(
                      current.entries(), edit.itemId(), current.assignments())));
    };
  }

  private @NotNull Edited swap(
      @NotNull UUID loadoutId,
      @NotNull LoadoutDraft draft,
      @NotNull String slot,
      @Nullable UUID itemId) {
    LoadoutPreviewRequest current = draft.current();
    LoadoutSwapDto plan =
        loadouts.planSwap(
            loadoutId,
            new LoadoutSwapRequest(
                current.entries(), new SlotEntryRequest(slot, itemId, null, null, null)));
    if (plan == null) {
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
    }
    return new Edited(
        draft.with(
            new LoadoutPreviewRequest(
                requests(plan.entries()), current.paintItemId(), current.assignments())),
        plan.dropped());
  }

  private static @NotNull Edited kept(@NotNull LoadoutDraft draft) {
    return new Edited(draft, List.of());
  }

  private static @NotNull LoadoutPreviewRequest reset(
      @NotNull LoadoutPreviewRequest current, @NotNull String slot) {
    return new LoadoutPreviewRequest(
        current.entries().stream()
            .filter(entry -> !atOrBelow(EquipmentChanges.key(entry.slot()), slot))
            .toList(),
        current.paintItemId(),
        current.assignments());
  }

  private static @NotNull LoadoutPreviewRequest assigned(
      @NotNull LoadoutPreviewRequest current, @NotNull String slot, @NotNull LoadoutEdit edit) {
    List<SlotAssignmentDto> assignments = new ArrayList<>(current.assignments());
    assignments.removeIf(it -> EquipmentChanges.key(it.slot()).equals(EquipmentChanges.key(slot)));
    if (edit.assignment() != null) {
      assignments.add(new SlotAssignmentDto(slot, edit.assignment()));
    }
    return new LoadoutPreviewRequest(current.entries(), current.paintItemId(), assignments);
  }

  private static boolean atOrBelow(@NotNull String slot, @NotNull String top) {
    return slot.equals(top) || slot.startsWith(top + PATH_SEPARATOR);
  }

  private static @NotNull String slotOf(@NotNull LoadoutEdit edit) {
    return required(edit.slot());
  }

  private static <V> @NotNull V required(@Nullable V value) {
    if (value == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
    return value;
  }

  private static @NotNull @Unmodifiable List<SlotEntryRequest> requests(
      @NotNull List<SlotEntryDto> entries) {
    return entries.stream()
        .map(entry ->
            new SlotEntryRequest(
                entry.slot(),
                entry.itemId(),
                entry.acquisition(),
                entry.blueprintGuid(),
                entry.qualities()))
        .toList();
  }
}
