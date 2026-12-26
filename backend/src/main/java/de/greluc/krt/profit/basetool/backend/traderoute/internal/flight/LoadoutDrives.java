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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Leaves out the drives a mission flight took from loadouts, for whoever may not see them
 * (REQ-TRADE-104). The ships of a mission flight stand one by one in its request.
 */
@UtilityClass
class LoadoutDrives {

  /**
   * Leaves the drives out of what the route counts with.
   *
   * @param ships the ships
   * @param fleet the units that fly them
   * @return the same ships
   */
  @NotNull
  @Unmodifiable
  static List<RouteJobShip> without(
      @NotNull List<RouteJobShip> ships, @NotNull List<FlownUnit> fleet) {
    return IntStream.range(0, ships.size())
        .mapToObj(position ->
            isOfLoadout(position, fleet) ? ships.get(position).withoutDrive() : ships.get(position))
        .toList();
  }

  /**
   * Leaves the drives out of the request.
   *
   * @param request the request
   * @param fleet the units that fly its ships
   * @return the same request
   */
  @NotNull
  static RouteRequest without(@NotNull RouteRequest request, @NotNull List<FlownUnit> fleet) {
    List<RouteShipEntry> entries = request.ships();
    return request.withShips(
        IntStream.range(0, entries.size())
            .mapToObj(position -> {
              RouteShipEntry entry = entries.get(position);
              RouteShipValues values = entry.values();
              return values == null || !isOfLoadout(position, fleet)
                  ? entry
                  : entry.withValues(values.withDrive(null));
            })
            .toList());
  }

  /**
   * Finds the ships that fly a drive of their loadout.
   *
   * @param fleet the units that fly them
   * @return their positions
   */
  @NotNull
  @Unmodifiable
  static Set<Integer> positionsIn(@NotNull List<FlownUnit> fleet) {
    return IntStream.range(0, fleet.size())
        .filter(position -> fleet.get(position).loadoutDrive())
        .boxed()
        .collect(Collectors.toUnmodifiableSet());
  }

  private static boolean isOfLoadout(int position, @NotNull List<FlownUnit> fleet) {
    return position < fleet.size() && fleet.get(position).loadoutDrive();
  }
}
