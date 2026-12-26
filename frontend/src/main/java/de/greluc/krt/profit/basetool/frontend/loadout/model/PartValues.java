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
 * The stored values of a part, which no rule adds up over the ship (REQ-LCALC-003).
 *
 * @param key tells it from the other parts with values, also after a new calculation
 * @param name the part
 * @param count how many equal ones are mounted
 * @param lines its values
 */
public record PartValues(
    @NotNull String key,
    @NotNull String name,
    int count,
    @NotNull @Unmodifiable List<PartValueLine> lines) {

  /**
   * Copies the values.
   *
   * @param key tells it from the other parts with values
   * @param name the part
   * @param count how many equal ones are mounted
   * @param lines its values
   */
  public PartValues {
    lines = List.copyOf(lines);
  }
}
