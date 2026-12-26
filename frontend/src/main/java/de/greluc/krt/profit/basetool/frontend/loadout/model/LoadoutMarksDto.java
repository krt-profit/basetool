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

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The loadout marks of some of the member's ships (REQ-LOADOUT-026).
 *
 * @param total how many loadouts the member has on all ships
 * @param ships the marks of the ships asked for that have a loadout
 */
@DtoMirror
public record LoadoutMarksDto(long total, @NotNull @Unmodifiable List<ShipLoadoutMark> ships) {

  /**
   * Copies the marks.
   *
   * @param total how many loadouts the member has on all ships
   * @param ships the marks
   */
  public LoadoutMarksDto {
    ships = List.copyOf(ships);
  }
}
