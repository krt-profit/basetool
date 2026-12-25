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
 * What the weapons one person fires deal (REQ-LCALC-006).
 *
 * @param name the pilot or the name of the mount
 * @param lines the values of the group
 */
public record WeaponGroupValues(
    @NotNull String name, @NotNull @Unmodifiable List<ValueLine> lines) {

  /**
   * Copies the values.
   *
   * @param name the pilot or the name of the mount
   * @param lines the values of the group
   */
  public WeaponGroupValues {
    lines = List.copyOf(lines);
  }
}
