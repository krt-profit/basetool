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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a save changes about a loadout's equipment (REQ-LOADOUT-005).
 *
 * @param written the entries that are new or differ from the stored ones
 * @param reset the slots that follow the default loadout again
 * @param paintChanged whether the paint differs
 * @param paintItemId the paint after the save, or {@code null} for the factory one
 */
record LoadoutEquipmentChange(
    @NotNull @Unmodifiable List<SlotEntry> written,
    @NotNull @Unmodifiable List<SlotEntry> reset,
    boolean paintChanged,
    @Nullable UUID paintItemId) {

  /**
   * Copies the lists.
   *
   * @param written the entries that are new or differ
   * @param reset the slots that follow the default loadout again
   * @param paintChanged whether the paint differs
   * @param paintItemId the paint after the save
   */
  LoadoutEquipmentChange {
    written = List.copyOf(written);
    reset = List.copyOf(reset);
  }

  /**
   * Compares the equipment a save asks for with the stored one.
   *
   * @param stored the stored equipment
   * @param wanted the equipment asked for
   * @return the difference
   */
  static @NotNull LoadoutEquipmentChange between(
      @NotNull LoadoutEquipment stored, @NotNull LoadoutEquipment wanted) {
    List<SlotEntry> written = new ArrayList<>();
    wanted
        .entries()
        .forEach((key, entry) -> {
          SlotEntry former = stored.entries().get(key);
          if (former == null || !entry.spelled(former.slot()).equals(former)) {
            written.add(entry);
          }
        });
    List<SlotEntry> reset =
        stored.entries().values().stream()
            .filter(entry -> !wanted.entries().containsKey(entry.key()))
            .toList();
    return new LoadoutEquipmentChange(
        written,
        reset,
        !Objects.equals(stored.paintItemId(), wanted.paintItemId()),
        wanted.paintItemId());
  }

  /**
   * Tells whether the save changes nothing.
   *
   * @return {@code true} when slots and paint stay
   */
  boolean isEmpty() {
    return written.isEmpty() && reset.isEmpty() && !paintChanged;
  }

  /**
   * Replaces the entries that are written.
   *
   * @param entries the entries to write
   * @return the change with those entries
   */
  @NotNull
  LoadoutEquipmentChange writing(@NotNull List<SlotEntry> entries) {
    return new LoadoutEquipmentChange(entries, reset, paintChanged, paintItemId);
  }

  /**
   * Describes the change for the audit row, without naming a slot or a part (REQ-LOADOUT-045).
   *
   * @param version the counter written
   * @return the numbers of slots set, emptied and reset, whether the paint changed and the counter
   */
  @NotNull
  AuditDetails auditDetails(long version) {
    long emptied = written.stream().filter(entry -> entry.itemId() == null).count();
    return AuditDetails.of("set", written.size() - emptied)
        .with("emptied", emptied)
        .with("reset", reset.size())
        .with("paintChanged", paintChanged)
        .with("version", version);
  }
}
