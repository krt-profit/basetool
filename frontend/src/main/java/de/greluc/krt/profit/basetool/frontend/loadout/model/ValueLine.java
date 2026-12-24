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
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One value of the calculator (REQ-LCALC-003, REQ-LCALC-004).
 *
 * @param labelKey the message key of its label
 * @param text the formatted value with its unit, or {@code null} when it is unknown
 * @param missing the names of the parts that state no value, so the sum is incomplete
 * @param assumptions what it rests on; a value with none is evidenced
 */
public record ValueLine(
    @NotNull String labelKey,
    @Nullable String text,
    @NotNull @Unmodifiable List<String> missing,
    @NotNull @Unmodifiable List<ValueAssumption> assumptions) {

  /**
   * Copies the lists.
   *
   * @param labelKey the message key of its label
   * @param text the formatted value
   * @param missing the parts without a value
   * @param assumptions what it rests on
   */
  public ValueLine {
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
}
