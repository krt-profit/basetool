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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Storage places for the write-path tests of REQ-P4K-039. */
public final class PlaceFixtures {

  /** Non-instantiable fixture holder. */
  private PlaceFixtures() {}

  /**
   * A place an admin hid, which no picker offers.
   *
   * @return the place, with a fresh id
   */
  public static @NotNull Location hiddenPlace() {
    return place("Hidden place", true);
  }

  /**
   * A place the pickers offer.
   *
   * @return the place, with a fresh id
   */
  public static @NotNull Location offeredPlace() {
    return place("Offered place", false);
  }

  private static @NotNull Location place(@NotNull String name, boolean hidden) {
    Location location = new Location();
    location.setId(UUID.randomUUID());
    location.setName(name);
    location.setHidden(hidden);
    return location;
  }
}
