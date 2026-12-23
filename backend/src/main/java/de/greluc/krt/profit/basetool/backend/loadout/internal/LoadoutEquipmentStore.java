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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Reads and writes the rows of what loadouts set on their slots (REQ-LOADOUT-003). */
@Component
@RequiredArgsConstructor
class LoadoutEquipmentStore {

  private final LoadoutEntryRepository entries;

  /**
   * Reads what a loadout sets.
   *
   * @param loadout the loadout
   * @return its entries and its paint
   */
  @NotNull
  LoadoutEquipment of(@NotNull Loadout loadout) {
    return LoadoutEquipment.of(
        rows(loadout.getId()).stream().map(LoadoutEquipmentStore::entry).toList(),
        loadout.getPaintItemId());
  }

  /**
   * Writes the changed entries of a loadout whose counter the caller has raised.
   *
   * @param loadoutId the loadout
   * @param change what changes
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void write(@NotNull UUID loadoutId, @NotNull LoadoutEquipmentChange change) {
    Map<String, LoadoutEntry> rows = new HashMap<>();
    rows(loadoutId).forEach(row -> rows.put(SlotEntry.key(row.getSlotPath()), row));
    entries.deleteAllInBatch(change.reset().stream().map(SlotEntry::key).map(rows::get).toList());
    entries.saveAllAndFlush(
        change.written().stream()
            .map(entry -> {
              LoadoutEntry row = rows.get(entry.key());
              return row == null ? row(loadoutId, entry) : changed(row, entry);
            })
            .toList());
  }

  /**
   * Copies the entries of a loadout into a new one.
   *
   * @param sourceId the loadout to copy
   * @param targetId the new loadout, which has none
   * @return how many entries were copied
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public int copy(@NotNull UUID sourceId, @NotNull UUID targetId) {
    List<LoadoutEntry> copies =
        rows(sourceId).stream().map(row -> row(targetId, entry(row))).toList();
    entries.saveAllAndFlush(copies);
    return copies.size();
  }

  /**
   * Counts the entries of a loadout.
   *
   * @param loadoutId the loadout
   * @return the number of slots the member set
   */
  long count(@NotNull UUID loadoutId) {
    return entries.countByLoadoutId(loadoutId);
  }

  private @NotNull List<LoadoutEntry> rows(@NotNull UUID loadoutId) {
    return entries.findByLoadoutIdInOrderBySlotPath(List.of(loadoutId));
  }

  /**
   * Reads a row.
   *
   * @param row the row
   * @return what the member set on its slot
   */
  private static @NotNull SlotEntry entry(@NotNull LoadoutEntry row) {
    Acquisition acquisition = row.getAcquisition();
    return new SlotEntry(
        row.getSlotPath(),
        row.getItemId(),
        acquisition == null
            ? null
            : new Provenance(
                acquisition, row.getBlueprintGuid(), StoredQuality.mapOf(row.getQualities())));
  }

  /**
   * Builds a new row.
   *
   * @param loadoutId the loadout
   * @param entry what the member set
   * @return the unsaved row
   */
  private static @NotNull LoadoutEntry row(@NotNull UUID loadoutId, @NotNull SlotEntry entry) {
    LoadoutEntry row = new LoadoutEntry();
    row.setLoadoutId(loadoutId);
    row.setSlotPath(entry.slot());
    return changed(row, entry);
  }

  /**
   * Puts an entry into a row.
   *
   * @param row the row of the entry's slot
   * @param entry what the member set
   * @return the row
   */
  private static @NotNull LoadoutEntry changed(
      @NotNull LoadoutEntry row, @NotNull SlotEntry entry) {
    Provenance provenance = entry.provenance();
    row.setItemId(entry.itemId());
    row.setAcquisition(provenance == null ? null : provenance.acquisition());
    row.setBlueprintGuid(provenance == null ? null : provenance.blueprintGuid());
    row.setQualities(provenance == null ? List.of() : StoredQuality.listOf(provenance.qualities()));
    return row;
  }
}
