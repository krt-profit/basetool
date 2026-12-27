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

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One value of the calculator (REQ-LCALC-003, REQ-LCALC-004).
 *
 * @param labelKey the message key of its label
 * @param text the formatted value with its unit, or {@code null} when it is unknown
 * @param types the damage types it consists of, each with its share where there are several
 * @param missing the names of the parts that state no value, so the sum is incomplete
 * @param assumptions what it rests on; a value with none is evidenced
 * @param difference how far it is from the basis, or {@code null} without a difference to show
 * @param kind what a report of a wrong value names it, or {@code null} when it cannot be reported
 * @param disputed whether three members reported it off (REQ-LCALC-011)
 */
public record ValueLine(
    @NotNull String labelKey,
    @Nullable String text,
    @NotNull @Unmodifiable List<String> types,
    @NotNull @Unmodifiable List<String> missing,
    @NotNull @Unmodifiable List<ValueAssumption> assumptions,
    @Nullable ValueDifference difference,
    @Nullable LoadoutValueKind kind,
    boolean disputed) {

  private static final Set<LoadoutValueKind> BRIEF =
      EnumSet.of(
          LoadoutValueKind.NOMINAL_DPS,
          LoadoutValueKind.BEAM_DPS,
          LoadoutValueKind.SHIELD_CAPACITY);

  /**
   * Copies the lists.
   *
   * @param labelKey the message key of its label
   * @param text the formatted value
   * @param types the damage types it consists of
   * @param missing the parts without a value
   * @param assumptions what it rests on
   * @param difference how far it is from the basis
   * @param kind what a report of a wrong value names it
   * @param disputed whether three members reported it off
   */
  public ValueLine {
    types = List.copyOf(types);
    missing = List.copyOf(missing);
    assumptions = List.copyOf(assumptions);
  }

  /**
   * Tells whether the value rests on an assumption.
   *
   * @return {@code true} for an estimate
   */
  public boolean estimated() {
    return !assumptions.isEmpty();
  }

  /**
   * Tells whether the game data leaves open how much normal cargo a mounted part holds.
   *
   * @return {@code true} for a cargo hold that lacks a part
   */
  public boolean holdUnstated() {
    return kind == LoadoutValueKind.CARGO && !missing.isEmpty();
  }

  /**
   * Tells whether a member can report the value as wrong.
   *
   * @return {@code true} for a stated value a report can name
   */
  public boolean reportable() {
    return kind != null && text != null;
  }

  /**
   * Tells whether the value is one of the few a narrow place names, damage and shield.
   *
   * @return {@code true} for those
   */
  public boolean brief() {
    return kind != null && BRIEF.contains(kind);
  }
}
