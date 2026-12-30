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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flown;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A flight as it stands: its route with its marks and how far it got (REQ-TRADE-133).
 *
 * @param request the working request of the route
 * @param ships what the route counts with for each ship, frozen at the start
 * @param route the whole route, what was flown included
 * @param fullPlan the cargo of the last full plan when the route was only cut from it, or {@code
 *     null} when the route is that plan
 * @param position where the convoy is
 * @param jobs the loading jobs of the whole route
 */
public record FlightState(
    @NotNull RouteRequest request,
    @NotNull @Unmodifiable List<RouteJobShip> ships,
    @NotNull TradeRoute route,
    @Nullable @Unmodifiable List<PlannedTrade> fullPlan,
    @NotNull ConvoyPosition position,
    @NotNull @Unmodifiable List<FlownTrade> jobs) {

  /** Copies the lists. */
  public FlightState {
    ships = List.copyOf(ships);
    fullPlan = fullPlan == null ? null : List.copyOf(fullPlan);
    jobs = List.copyOf(jobs);
  }

  /**
   * Tells whether something of the route is done, so that only its rest can be planned.
   *
   * @return {@code false} at the first stop before the first tick
   */
  public boolean isUnderway() {
    return position.openStop() > 0 || jobs.stream().anyMatch(FlownTrade::isTicked);
  }

  /**
   * Reads the cargo of the last full plan, which a kept plan refers to (REQ-TRADE-057).
   *
   * @return the trades, whatever became of them since
   */
  @NotNull
  @Unmodifiable
  public List<PlannedTrade> lastFullPlan() {
    return Objects.requireNonNullElseGet(fullPlan, () -> PlannedTrade.of(route));
  }

  /**
   * Books what was traded so far.
   *
   * @return the books
   */
  @NotNull
  public FlightLedger done() {
    return FlightLedger.ofDone(jobs, ships.size());
  }

  /**
   * Books what was traded and what is still planned.
   *
   * @return the books
   */
  @NotNull
  public FlightLedger all() {
    return FlightLedger.ofAll(jobs, ships.size(), position.openStop());
  }

  /**
   * Books what was traded and, with the safety margin, what is still planned (REQ-TRADE-200).
   *
   * @return the books
   */
  @NotNull
  public FlightLedger allCautious() {
    return FlightLedger.ofAll(
        FlownRoute.cautious(jobs, route.stops()), ships.size(), position.openStop());
  }

  /**
   * Counts the cash each ship has at hand, its starting capital with what its trades changed.
   *
   * @return hundredths of an aUEC per ship, {@code null} for a ship with unlimited cash
   */
  @NotNull
  @Unmodifiable
  public List<@Nullable Long> cashAtHand() {
    List<Long> capitals =
        request.entryPerShip().stream().map(RouteShipEntry::startingCapital).toList();
    List<ShipAccount> accounts = done().ships();
    return Stream.iterate(0, ship -> ship < accounts.size(), ship -> ship + 1)
        .map(ship -> {
          Long capital = capitals.get(ship);
          return capital == null
              ? null
              : RouteDescriber.hundredths(capital) + accounts.get(ship).cash();
        })
        .toList();
  }
}
