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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import org.jetbrains.annotations.NotNull;

/**
 * Whether a hangar row is a member's own ship or a loaner the system keeps, as a notice names it
 * (REQ-HANGAR-005). A notice carries the constant's name as its {@code kindCode}, which picks the
 * loaner wording; unlike the origin, it is no purchase data.
 */
public enum ShipKind {

  /** A ship the member holds themselves, whatever its origin. */
  SHIP,

  /** A loaner the system keeps while the member holds a granting ship (REQ-HANGAR-035). */
  LOANER;

  /**
   * Returns the kind of a hangar row.
   *
   * @param ship the row
   * @return {@link #LOANER} for a loaner, {@link #SHIP} for every other row
   */
  @NotNull
  public static ShipKind of(@NotNull Ship ship) {
    return ship.isLoaner() ? LOANER : SHIP;
  }
}
