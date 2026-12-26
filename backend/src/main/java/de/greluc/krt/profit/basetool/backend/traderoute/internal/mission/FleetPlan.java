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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoute;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A plan as a mission stores it, with the units it is for (REQ-TRADE-099).
 *
 * @param content the request and the route
 * @param fleet the units in the order of the plan's ships, or none
 */
record FleetPlan(@NotNull RouteContent content, @NotNull @Unmodifiable List<FleetMember> fleet) {

  /** Copies the list. */
  FleetPlan {
    fleet = List.copyOf(fleet);
  }

  /**
   * Makes a computed route the plan of some units. Only the ships the units have now are accepted,
   * and the plan says of a loadout what those ships bring, whichever ones it was computed with
   * (REQ-TRADE-104). Without a unit the starting capital stays with the member who set it.
   *
   * @param found the computed route
   * @param units the units in the order of its ships, or none
   * @param board what the units fly today
   * @return the plan
   * @throws TradeRouteProblemException when a unit's ship is not the one the route was computed for
   */
  @NotNull
  static FleetPlan of(
      @NotNull JobRoute found, @NotNull List<UUID> units, @NotNull FleetBoard board) {
    RouteContent computed =
        new RouteContent(found.request(), found.ships(), found.route(), found.dataVersion());
    if (units.isEmpty()) {
      return new FleetPlan(computed.withoutFleet(), List.of());
    }
    List<RouteShipEntry> entries = found.request().ships();
    if (entries.size() != units.size()) {
      throw fleetChanged();
    }
    List<FleetShip> ships =
        IntStream.range(0, entries.size())
            .mapToObj(position ->
                board
                    .find(units.get(position))
                    .filter(ship -> ship.obstacle() == null && ship.isIn(entries.get(position)))
                    .orElseThrow(FleetPlan::fleetChanged))
            .toList();
    RouteContent plan = computed.withoutHangarShips();
    return new FleetPlan(
        new RouteContent(
            plan.getRequest()
                .withShips(
                    IntStream.range(0, ships.size())
                        .mapToObj(position -> ships.get(position).restated(entries.get(position)))
                        .toList()),
            IntStream.range(0, ships.size())
                .mapToObj(position ->
                    ships
                        .get(position)
                        .restated(plan.getShips().get(position), entries.get(position)))
                .toList(),
            plan.getRoute(),
            plan.getDataVersion()),
        IntStream.range(0, ships.size())
            .mapToObj(position -> ships.get(position).member(entries.get(position)))
            .toList());
  }

  /**
   * Refuses a fleet whose ships are not those of the plan.
   *
   * @return the problem to throw
   */
  @NotNull
  static TradeRouteProblemException fleetChanged() {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_FLEET_CHANGED, "error.traderoute.fleet.changed");
  }
}
