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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A request the current data can answer.
 *
 * @param request the request, without the lists' entries nobody knows any more
 * @param query what the engine searches
 * @param forced the forced terminals of the request that count
 * @param data the data version the request was checked against and is computed on
 * @param snapshot that data with its prices judged at the time of the request
 * @param travel under which conditions the legs between its stops are computed
 * @param ships what the route counts with for each ship
 * @param vanished how many avoided connections and systems there are no more; the request leaves
 *     them out
 */
public record ResolvedRequest(
    @NotNull RouteRequest request,
    @With @NotNull RouteQuery query,
    @NotNull @Unmodifiable Set<UUID> forced,
    @NotNull RouteData data,
    @NotNull RouteSnapshot snapshot,
    @NotNull TravelConditions travel,
    @NotNull @Unmodifiable List<RouteJobShip> ships,
    int vanished) {

  /** Copies the ships. */
  public ResolvedRequest {
    forced = Set.copyOf(forced);
    ships = List.copyOf(ships);
  }

  /**
   * Tells whether the ships alone make every duration an estimate (REQ-TRADE-016).
   *
   * @return {@code true} when something stands in for the hold or the drive of one of them
   */
  boolean hasEstimatedShip() {
    return ships.stream().anyMatch(ship -> ship.values().restOnEstimate());
  }
}
