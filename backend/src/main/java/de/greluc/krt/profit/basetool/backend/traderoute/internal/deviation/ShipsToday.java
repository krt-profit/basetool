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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.deviation;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What became of the ships of a stored route.
 *
 * @param ships what a route counts with for each ship today; empty when it cannot be computed
 * @param gone the positions of the hangar ships the member no longer has
 * @param withoutCargo the positions of the hangar ships without room for cargo
 * @param refused the positions of the ships that cannot fly the route any more
 */
public record ShipsToday(
    @NotNull @Unmodifiable List<RouteJobShip> ships,
    @NotNull @Unmodifiable Set<Integer> gone,
    @NotNull @Unmodifiable Set<Integer> withoutCargo,
    @NotNull @Unmodifiable Set<Integer> refused) {

  /** Copies the collections. */
  public ShipsToday {
    ships = List.copyOf(ships);
    gone = Set.copyOf(gone);
    withoutCargo = Set.copyOf(withoutCargo);
    refused = Set.copyOf(refused);
  }
}
