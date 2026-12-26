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
 * One stored value of a part, written for the reader (REQ-LCALC-003).
 *
 * @param label what the value is
 * @param text the value with its unit
 * @param assumptions what it rests on, empty when it is evidenced (REQ-LCALC-001)
 */
public record PartValueLine(
    @NotNull String label,
    @NotNull String text,
    @NotNull @Unmodifiable List<ValueAssumption> assumptions) {

  /**
   * Copies the assumptions.
   *
   * @param label what the value is
   * @param text the value with its unit
   * @param assumptions what it rests on
   */
  public PartValueLine {
    assumptions = List.copyOf(assumptions);
  }

  /**
   * Tells whether the value is an estimate.
   *
   * @return {@code true} when it rests on an assumption
   */
  public boolean estimated() {
    return !assumptions.isEmpty();
  }
}
