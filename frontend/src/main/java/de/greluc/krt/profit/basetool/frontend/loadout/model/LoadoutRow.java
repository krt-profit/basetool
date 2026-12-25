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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One row of the slot table: a slot, or a run of equal neighbours (REQ-LOADOUT-028,
 * REQ-LOADOUT-031).
 *
 * @param name the slot's derived name in the page's language
 * @param depth how many listed slots stand above it
 * @param slot the slot, for a run its first one
 * @param values the key values of its part, for a run those of one slot
 * @param members the rows of a run, empty for a single slot
 */
public record LoadoutRow(
    @NotNull String name,
    int depth,
    @NotNull ResolvedSlotDto slot,
    @NotNull @Unmodifiable List<RowValue> values,
    @NotNull @Unmodifiable List<LoadoutRow> members) {

  /** The deepest indentation the table draws. */
  private static final int MAX_INDENT = 4;

  /**
   * Copies the lists.
   *
   * @param name the slot's name
   * @param depth how many listed slots stand above it
   * @param slot the slot
   * @param values the key values
   * @param members the rows of a run
   */
  public LoadoutRow {
    values = List.copyOf(values);
    members = List.copyOf(members);
  }

  /**
   * Returns the step the row is indented by.
   *
   * @return the depth, at most {@value #MAX_INDENT}
   */
  public int indent() {
    return Math.min(depth, MAX_INDENT);
  }

  /**
   * Tells whether the member can mount another part.
   *
   * @return {@code false} for a fixed slot and for one that shares its path
   */
  public boolean changeable() {
    return !slot.fixed() && !slot.pathShared();
  }

  /**
   * Tells whether the member set the slot and the entry counts.
   *
   * @return {@code true} for an entry that holds
   */
  public boolean set() {
    return slot.origin() == PartOrigin.ENTRY;
  }

  /**
   * Tells whether the factory part stands in for an entry that no longer holds.
   *
   * @return {@code true} for a stale entry
   */
  public boolean stale() {
    return slot.origin() == PartOrigin.STAND_IN;
  }

  /**
   * Tells whether nobody has checked that the slot takes the member's part.
   *
   * @return {@code true} for an entry with an unverified fit
   */
  public boolean unverified() {
    ResolvedEntryDto entry = slot.entry();
    return entry != null && !entry.stale() && entry.verdict() == LoadoutFitVerdict.UNVERIFIED;
  }
}
