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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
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
import org.jetbrains.annotations.Nullable;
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
  private final MissionFlightDesk missions;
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
   * Locks a flight until the transaction ends: the member's own one, or on the web the one of a
   * mission's fleet the member may fly.
   *
   * @param flightId the flight
   * @param owner who asks
   * @return the flight
   * @throws TradeRouteProblemException when there is no such flight for the member
   * @throws org.springframework.security.access.AccessDeniedException for a mission flight the
   *     member may only watch
   */
  @NotNull
  LoadedFlight lock(@NotNull UUID flightId, @NotNull JobOwner owner) {
    UUID memberId = owner.memberId();
    Flight flight =
        (owner.channel().isExchange()
                ? flights.lockOwn(flightId, memberId)
                : flights.lockOwnOrMission(flightId, memberId))
            .orElseThrow(RunningFlights::none);
    if (flight.isOfMission()) {
      missions.requireFlyer(flight.flownRouteId(), flight.getFleet(), memberId);
    }
    return loaded(flight);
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
   * @param writer who starts it
   * @return the flight with a loading job per trade and ship
   * @throws TradeRouteProblemException when the route has a single stop
   */
  @NotNull
  LoadedFlight start(@NotNull Flight flight, @NotNull FlightWriter writer) {
    if (flight.getPlan().getRoute().ownStops().size() < RouteRequestLimits.MIN_STOPS) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_STOPS_INVALID, "error.traderoute.flight.stops");
    }
    touch(flight, writer);
    Flight stored = flights.saveAndFlush(flight);
    List<FlightLoading> jobs =
        FlownRoute.plannedJobs(stored.getPlan().getRoute().stops()).stream()
            .map(job -> FlightLoading.of(stored.getId(), job))
            .toList();
    metrics.started(stored);
    announce(
        stored,
        writer.owner().memberId(),
        new FlightEvent.Started(
            stored.getPlan().getRoute().stops().size(), stored.getShips().size()));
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
   * Stores a changed flight and announces the change.
   *
   * @param loaded the flight
   * @param writer who changed it
   * @param event what changed
   */
  void write(
      @NotNull LoadedFlight loaded, @NotNull FlightWriter writer, @NotNull FlightEvent event) {
    touch(loaded.flight(), writer);
    flights.flush();
    announce(loaded.flight(), writer.owner().memberId(), event);
  }

  /**
   * Tells every open page of a flight what happened, and the audit of the mission it belongs to.
   *
   * @param flight the flight
   * @param memberId who did it, or {@code null} for whoever acts at present
   * @param event what happened
   */
  void announce(@NotNull Flight flight, @Nullable UUID memberId, @NotNull FlightEvent event) {
    if (flight.isOfMission()) {
      missions.happened(flight.flownRouteId(), flight.getId(), memberId, event);
    } else {
      liveSync.flightChanged(flight.pilotId());
    }
  }

  /** Notes the write; a mission flight keeps no device, since the others would read it. */
  private void touch(@NotNull Flight flight, @NotNull FlightWriter writer) {
    flight.setLastWriteAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
    RouteJobChannel channel = writer.owner().channel();
    flight.setLastClient(channel.clientId());
    flight.setLastDevice(channel.isExchange() || flight.isOfMission() ? null : writer.device());
  }

  /**
   * Refuses a request whose flight has ended (REQ-TRADE-135).
   *
   * @return the refusal
   */
  @NotNull
  static TradeRouteProblemException startUsed() {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_START_USED, "error.traderoute.flight.startUsed");
  }

  @NotNull
  private static TradeRouteProblemException none() {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT, "error.traderoute.flight.none");
  }
}
