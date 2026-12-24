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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.PartQualityDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** Maps what the module stores to the records its callers read. */
final class LoadoutDtos {

  private LoadoutDtos() {}

  /**
   * Maps a loadout.
   *
   * @param loadout the stored loadout
   * @return its name, link and their counter
   */
  static @NotNull LoadoutDto loadout(@NotNull Loadout loadout) {
    return new LoadoutDto(
        loadout.getId(),
        loadout.getName(),
        loadout.getErkulUrl(),
        loadout.getLabelVersion(),
        loadout.getCreatedAt());
  }

  /**
   * Maps what a loadout sets.
   *
   * @param loadout the stored loadout
   * @param equipment what it sets
   * @return the slots, the paint and their counter
   */
  static @NotNull LoadoutEquipmentDto equipment(
      @NotNull Loadout loadout, @NotNull LoadoutEquipment equipment) {
    return new LoadoutEquipmentDto(
        loadout.getId(),
        loadout.getShipId(),
        loadout.getEquipmentVersion(),
        loadout.getBuildVersion(),
        equipment.paintItemId(),
        equipment.entries().values().stream().map(LoadoutDtos::entry).toList(),
        equipment.assignments().values().stream().map(LoadoutDtos::assignment).toList());
  }

  /**
   * Maps an entry.
   *
   * @param entry the entry
   * @return the slot with its part and what is recorded about it
   */
  static @NotNull SlotEntryDto entry(@NotNull SlotEntry entry) {
    Provenance provenance = entry.provenance();
    return provenance == null
        ? new SlotEntryDto(entry.slot(), entry.itemId(), null, null, List.of())
        : new SlotEntryDto(
            entry.slot(),
            entry.itemId(),
            provenance.acquisition(),
            provenance.blueprintGuid(),
            PartQualityDto.listOf(provenance.qualities()));
  }

  /**
   * Returns the request that asks for an entry as it is.
   *
   * @param entry the entry
   * @return the request {@link LoadoutRequests} reads the same entry from
   */
  static @NotNull SlotEntryRequest request(@NotNull SlotEntry entry) {
    SlotEntryDto stored = entry(entry);
    return new SlotEntryRequest(
        stored.slot(),
        stored.itemId(),
        stored.acquisition(),
        stored.blueprintGuid(),
        stored.qualities());
  }

  /**
   * Maps a weapon assignment.
   *
   * @param stored the assignment
   * @return the slot and who fires it
   */
  static @NotNull SlotAssignmentDto assignment(@NotNull SlotAssignment stored) {
    return new SlotAssignmentDto(stored.slot(), stored.assignment());
  }

  /**
   * Maps a ship's mark.
   *
   * @param active the mark
   * @return the active loadout, or none, and the ship's counter
   */
  static @NotNull ActiveLoadoutDto active(@NotNull ActiveLoadout active) {
    boolean marked = active.getLoadoutId() != null;
    return new ActiveLoadoutDto(
        active.getLoadoutId(), marked ? active.getMarkedAt() : null, active.getMarkVersion());
  }

  /**
   * Maps a private note.
   *
   * @param note the note
   * @param withoutSlot whether the ship has no such slot at present
   * @return the note for its owner
   */
  static @NotNull LoadoutNoteDto note(@NotNull LoadoutNote note, boolean withoutSlot) {
    return new LoadoutNoteDto(
        note.getId(), note.getSlotPath(), note.getText(), note.getVersion(), withoutSlot);
  }
}
