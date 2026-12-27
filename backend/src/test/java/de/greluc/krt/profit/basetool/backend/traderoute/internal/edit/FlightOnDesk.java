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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ConcealedDrives;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.ConvoyPosition;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.EditedFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightState;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.PlannedTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** A flight in memory that takes over every edited route. */
final class FlightOnDesk implements FlightRoutes {

  private static final UUID ID = new UUID(7, 7);

  private FlightState state;
  private long counter;

  /** Starts the only route of a job. */
  void start(RouteJob job) {
    TradeRoute route = EditDesk.routeOf(job);
    state =
        new FlightState(
            job.request(),
            job.ships(),
            route,
            null,
            ConvoyPosition.START,
            FlownRoute.plannedJobs(route.stops()));
  }

  FlightState state() {
    return state;
  }

  /** Flies on to a stop. */
  void at(int stop) {
    moveTo(2 * stop);
  }

  /** Flies towards a stop. */
  void towards(int stop) {
    moveTo(2 * stop - 1);
  }

  private void moveTo(int step) {
    state =
        new FlightState(
            state.request(),
            state.ships(),
            state.route(),
            state.fullPlan(),
            new ConvoyPosition(step),
            state.jobs());
  }

  /** Ticks a job of the first ship as planned. */
  void tick(int stop, String commodity, TradeSide side) {
    FlownTrade planned = job(new FlownTrade.Key(stop, 0, RouteWorld.id(commodity), side));
    tick(0, stop, commodity, side, planned.plannedScu(), planned.plannedPrice() / 100);
  }

  /** Ticks a job with what was traded. */
  void tick(int ship, int stop, String commodity, TradeSide side, int scu, long price) {
    FlownTrade.Key key = new FlownTrade.Key(stop, ship, RouteWorld.id(commodity), side);
    FlownTrade ticked = job(key);
    List<FlownTrade> jobs =
        state.jobs().stream()
            .map(job ->
                job.equals(ticked)
                    ? new FlownTrade(
                        key,
                        job.plannedScu(),
                        job.plannedPrice(),
                        new FlownTrade.Actual(scu, price * 100))
                    : job)
            .toList();
    state =
        new FlightState(
            state.request(),
            state.ships(),
            state.route(),
            state.fullPlan(),
            state.position(),
            jobs);
  }

  private FlownTrade job(FlownTrade.Key key) {
    return state.jobs().stream().filter(job -> job.key().equals(key)).findFirst().orElseThrow();
  }

  RouteBase base() {
    return new RouteBase(null, null, ID, counter);
  }

  @Override
  public FlightBase read(RouteBase base, JobOwner owner) {
    return new FlightBase(ID, counter, "v", state, false, null, ConcealedDrives.NONE);
  }

  @Override
  public Optional<TradeRouteResult> apply(
      EditedFlight edited,
      JobOwner owner,
      RouteRequest request,
      TradeRouteResult result,
      BooleanSupplier wanted) {
    if (!result.routes().isEmpty()) {
      TradeRoute route = result.routes().getFirst();
      state =
          new FlightState(
              request,
              state.ships(),
              route,
              PlannedTrade.cutFrom(route),
              state.position(),
              new FlownRoute(state).jobsOf(route.stops()));
      counter++;
    }
    return Optional.of(result);
  }
}
