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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import org.jetbrains.annotations.NotNull;

/** Which ship types the ship-type list holds (REQ-P4K-080). */
public enum ShipTypeListing {

  /** The types the mission, template and profit pickers offer. */
  OFFERED,

  /** The types a member may hold: the offered ones and the concept ships that are not hidden. */
  HOLDABLE,

  /** Every type, hidden and retired ones included. */
  ALL;

  /**
   * Returns the listing the list's two flags ask for; {@code includeHidden} wins.
   *
   * @param includeHidden whether every type is wanted
   * @param holdable whether the types a member may hold are wanted
   * @return {@link #ALL}, else {@link #HOLDABLE}, else {@link #OFFERED}
   */
  public static @NotNull ShipTypeListing of(boolean includeHidden, boolean holdable) {
    if (includeHidden) {
      return ALL;
    }
    return holdable ? HOLDABLE : OFFERED;
  }
}
