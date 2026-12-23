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

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Reads and writes the rows of what loadouts set on their slots (REQ-LOADOUT-003). */
@Component
@RequiredArgsConstructor
class LoadoutEquipmentStore {

  private final LoadoutEntryRepository entries;
  private final LoadoutWeaponAssignmentRepository assignments;

  /**
   * Reads what a loadout sets.
   *
   * @param loadout the loadout
   * @return its entries, its weapon assignments and its paint
   */
  @NotNull
  LoadoutEquipment of(@NotNull Loadout loadout) {
    return LoadoutEquipment.of(
        rows(loadout.getId()).stream().map(LoadoutEquipmentStore::entry).toList(),
        assignmentRows(loadout.getId()).stream().map(LoadoutEquipmentStore::assignment).toList(),
        loadout.getPaintItemId());
  }

  /**
   * Reads the entries and paints of some loadouts with one query, without their weapon assignments.
   *
   * @param headers the loadouts
   * @return the parts each of them sets, by loadout
   */
  @NotNull
  @Unmodifiable
  Map<UUID, LoadoutEquipment> partsOf(@NotNull Collection<LoadoutHeader> headers) {
    Map<UUID, List<SlotEntry>> byLoadout =
        entries
            .findByLoadoutIdInOrderBySlotPath(
                headers.stream().map(LoadoutHeader::loadoutId).toList())
            .stream()
            .collect(
                Collectors.groupingBy(
                    LoadoutEntry::getLoadoutId,
                    Collectors.mapping(LoadoutEquipmentStore::entry, Collectors.toList())));
    return headers.stream()
        .collect(
            Collectors.toUnmodifiableMap(
                LoadoutHeader::loadoutId,
                header ->
                    LoadoutEquipment.of(
                        byLoadout.getOrDefault(header.loadoutId(), List.of()),
                        List.of(),
                        header.paintItemId())));
  }

  /**
   * Writes the changed slots of a loadout whose counter the caller has raised.
   *
   * @param loadoutId the loadout
   * @param change what changes
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void write(@NotNull UUID loadoutId, @NotNull LoadoutEquipmentChange change) {
    if (!change.entries().isEmpty()) {
      writeEntries(loadoutId, change.entries());
    }
    if (!change.assignments().isEmpty()) {
      writeAssignments(loadoutId, change.assignments());
    }
  }

  private void writeEntries(@NotNull UUID loadoutId, @NotNull SlotChanges<SlotEntry> changes) {
    Map<String, LoadoutEntry> rows = new HashMap<>();
    rows(loadoutId).forEach(row -> rows.put(SlotEntry.key(row.getSlotPath()), row));
    entries.deleteAllInBatch(
        changes.removed().stream().map(SlotEntry::key).map(rows::get).toList());
    entries.saveAllAndFlush(
        changes.written().stream()
            .map(entry -> {
              LoadoutEntry row = rows.get(entry.key());
              return row == null ? row(loadoutId, entry) : changed(row, entry);
            })
            .toList());
  }

  private void writeAssignments(
      @NotNull UUID loadoutId, @NotNull SlotChanges<SlotAssignment> changes) {
    Map<String, LoadoutWeaponAssignmentRow> rows = new HashMap<>();
    assignmentRows(loadoutId).forEach(row -> rows.put(SlotEntry.key(row.getSlotPath()), row));
    assignments.deleteAllInBatch(
        changes.removed().stream().map(SlotAssignment::key).map(rows::get).toList());
    assignments.saveAllAndFlush(
        changes.written().stream()
            .map(assignment -> {
              LoadoutWeaponAssignmentRow row = rows.get(assignment.key());
              if (row == null) {
                return row(loadoutId, assignment);
              }
              row.setAssignment(assignment.assignment());
              return row;
            })
            .toList());
  }

  /**
   * Copies the entries and the weapon assignments of a loadout into a new one.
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
    assignments.saveAllAndFlush(
        assignmentRows(sourceId).stream().map(row -> row(targetId, assignment(row))).toList());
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

  private @NotNull List<LoadoutWeaponAssignmentRow> assignmentRows(@NotNull UUID loadoutId) {
    return assignments.findByLoadoutIdOrderBySlotPath(loadoutId);
  }

  private static @NotNull SlotAssignment assignment(@NotNull LoadoutWeaponAssignmentRow row) {
    return new SlotAssignment(row.getSlotPath(), row.getAssignment());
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
   * Builds a new row of a weapon assignment.
   *
   * @param loadoutId the loadout
   * @param assignment what the member set
   * @return the unsaved row
   */
  private static @NotNull LoadoutWeaponAssignmentRow row(
      @NotNull UUID loadoutId, @NotNull SlotAssignment assignment) {
    LoadoutWeaponAssignmentRow row = new LoadoutWeaponAssignmentRow();
    row.setLoadoutId(loadoutId);
    row.setSlotPath(assignment.slot());
    row.setAssignment(assignment.assignment());
    return row;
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
