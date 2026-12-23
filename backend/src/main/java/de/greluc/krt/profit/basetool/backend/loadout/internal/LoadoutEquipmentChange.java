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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a save changes about a loadout's equipment (REQ-LOADOUT-005).
 *
 * @param entries the entries written, and the slots that follow the default loadout again
 * @param assignments the weapon assignments written, and those the preset decides again
 * @param paintChanged whether the paint differs
 * @param paintItemId the paint after the save, or {@code null} for the factory one
 */
record LoadoutEquipmentChange(
    @NotNull SlotChanges<SlotEntry> entries,
    @NotNull SlotChanges<SlotAssignment> assignments,
    boolean paintChanged,
    @Nullable UUID paintItemId) {

  /**
   * Compares the equipment a save asks for with the stored one.
   *
   * @param stored the stored equipment
   * @param wanted the equipment asked for
   * @return the difference
   */
  static @NotNull LoadoutEquipmentChange between(
      @NotNull LoadoutEquipment stored, @NotNull LoadoutEquipment wanted) {
    return new LoadoutEquipmentChange(
        SlotChanges.between(stored.entries(), wanted.entries()),
        SlotChanges.between(stored.assignments(), wanted.assignments()),
        !Objects.equals(stored.paintItemId(), wanted.paintItemId()),
        wanted.paintItemId());
  }

  /**
   * Tells whether the save changes nothing.
   *
   * @return {@code true} when slots, assignments and paint stay
   */
  boolean isEmpty() {
    return entries.isEmpty() && assignments.isEmpty() && !paintChanged;
  }

  /**
   * Lists the items the written slots and a changed paint name.
   *
   * @return the items
   */
  @NotNull
  Set<UUID> writtenItems() {
    return Stream.concat(
            entries.written().stream().map(SlotEntry::itemId),
            Stream.ofNullable(paintItemId).filter(_ -> paintChanged))
        .filter(Objects::nonNull)
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Replaces the settings that are written.
   *
   * @param writtenEntries the entries to write
   * @param writtenAssignments the weapon assignments to write
   * @return the change with those settings
   */
  @NotNull
  LoadoutEquipmentChange writing(
      @NotNull List<SlotEntry> writtenEntries, @NotNull List<SlotAssignment> writtenAssignments) {
    return new LoadoutEquipmentChange(
        entries.writing(writtenEntries),
        assignments.writing(writtenAssignments),
        paintChanged,
        paintItemId);
  }

  /**
   * Describes the change for the audit row, without naming a slot or a part (REQ-LOADOUT-045).
   *
   * @param version the counter written
   * @return the numbers of slots set, emptied and reset, whether the paint and an assignment
   *     changed, and the counter
   */
  @NotNull
  AuditDetails auditDetails(long version) {
    long emptied = entries.written().stream().filter(entry -> entry.itemId() == null).count();
    return AuditDetails.of("set", entries.written().size() - emptied)
        .with("emptied", emptied)
        .with("reset", entries.removed().size())
        .with("paintChanged", paintChanged)
        .with("assignmentChanged", !assignments.isEmpty())
        .with("version", version);
  }
}
