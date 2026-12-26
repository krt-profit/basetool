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

import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Loads and stores the running flights for the services that change them, in their transaction. */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class RunningFlights {

  private final FlightRepository flights;
  private final FlightLoadingRepository loadings;
  private final FlightMetrics metrics;
  private final TradeRouteLiveSync liveSync;
  private final Clock clock;

  /**
   * Reads the flight of a member.
   *
   * @param memberId the member
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no route
   */
  @NotNull
  LoadedFlight current(@NotNull UUID memberId) {
    return flights.findByUserId(memberId).map(this::loaded).orElseThrow(RunningFlights::none);
  }

  /**
   * Locks the flight of a member until the transaction ends.
   *
   * @param memberId the member
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no route
   */
  @NotNull
  LoadedFlight lockCurrent(@NotNull UUID memberId) {
    return flights.lockByUserId(memberId).map(this::loaded).orElseThrow(RunningFlights::none);
  }

  /**
   * Locks a flight until the transaction ends.
   *
   * @param flightId the flight
   * @param memberId the member
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no such route
   */
  @NotNull
  LoadedFlight lock(@NotNull UUID flightId, @NotNull UUID memberId) {
    return flights.lockOwn(flightId, memberId).map(this::loaded).orElseThrow(RunningFlights::none);
  }

  @NotNull
  LoadedFlight loaded(@NotNull Flight flight) {
    return new LoadedFlight(flight, loadings.findByFlightId(flight.getId()));
  }

  /**
   * Refuses a write to the route that is based on an older one.
   *
   * @param flight the flight
   * @param routeCounter the counter the caller sees
   */
  void requireCurrent(@NotNull Flight flight, long routeCounter) {
    if (flight.getRouteCounter() != routeCounter) {
      metrics.conflict(FlightMetrics.Part.ROUTE);
      OptimisticLock.checkRequired(
          flight.getRouteCounter(), routeCounter, Flight.class, flight.getId());
    }
  }

  /**
   * Stores a new flight.
   *
   * @param flight the flight with its route
   * @param owner who starts it
   * @return the flight with a loading job per trade and ship
   */
  @NotNull
  LoadedFlight start(@NotNull Flight flight, @NotNull JobOwner owner) {
    touch(flight, owner);
    Flight stored = flights.saveAndFlush(flight);
    List<FlightLoading> jobs =
        FlownRoute.plannedJobs(stored.getPlan().getRoute().stops()).stream()
            .map(job -> FlightLoading.of(stored.getId(), job))
            .toList();
    metrics.started();
    liveSync.flightChanged(owner.memberId());
    return new LoadedFlight(stored, loadings.saveAllAndFlush(jobs));
  }

  /**
   * Replaces the route of a flight. A loading job keeps its row as long as its trade stays; its
   * version moves when the planned quantity or price changes. Jobs of a stop the new route does not
   * plan any more stay as they are, also when the convoy went back there.
   *
   * @param loaded the flight
   * @param plan the new route, equal to the current one in what is done
   * @return the flight with its new loading jobs
   */
  @NotNull
  LoadedFlight replacePlan(@NotNull LoadedFlight loaded, @NotNull FlightPlan plan) {
    int firstPlanned = Math.max(loaded.position().openStop(), plan.getPlannedFromStop());
    Map<FlownTrade.Key, FlownTrade> wanted =
        new FlownRoute(loaded.state())
            .jobsOf(plan.getRoute().stops()).stream()
                .filter(job -> !job.isTicked() && job.key().stop() >= firstPlanned)
                .collect(Collectors.toMap(FlownTrade::key, Function.identity()));
    List<FlightLoading> kept = new ArrayList<>();
    List<FlightLoading> dropped = new ArrayList<>();
    for (FlightLoading row : loaded.loadings()) {
      FlownTrade planned = wanted.remove(row.key());
      if (planned != null) {
        row.plan(planned);
      }
      boolean settled = row.isTicked() || row.getStopIndex() < firstPlanned;
      (planned != null || settled ? kept : dropped).add(row);
    }
    UUID flightId = loaded.flight().getId();
    wanted.values().forEach(job -> kept.add(FlightLoading.of(flightId, job)));
    loadings.deleteAll(dropped);
    loaded.flight().setPlan(plan);
    loaded.flight().setRouteCounter(loaded.flight().getRouteCounter() + 1);
    return new LoadedFlight(loaded.flight(), loadings.saveAll(kept));
  }

  /**
   * Stores a changed flight and tells the member's other pages.
   *
   * @param loaded the flight
   * @param owner who changed it
   */
  void write(@NotNull LoadedFlight loaded, @NotNull JobOwner owner) {
    touch(loaded.flight(), owner);
    flights.flush();
    liveSync.flightChanged(owner.memberId());
  }

  private void touch(@NotNull Flight flight, @NotNull JobOwner owner) {
    flight.setLastWriteAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
    flight.setLastClient(owner.channel().clientId());
  }

  @NotNull
  private static TradeRouteProblemException none() {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT, "error.traderoute.flight.none");
  }
}
