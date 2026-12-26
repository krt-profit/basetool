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

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOutcome;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStartRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteService;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lets a member fly a computed route (REQ-TRADE-134, REQ-TRADE-135). */
@Service
@RequiredArgsConstructor
public class FlightStarting {

  private final JobRoutes computed;
  private final SavedRouteService saved;
  private final UnitRouteService units;
  private final FlightRepository repository;
  private final RunningFlights flights;
  private final FlightEnding ending;
  private final FlightViews views;
  private final Clock clock;

  /**
   * Starts a flight. A running flight ends as abandoned when the request names it.
   *
   * @param owner the member and the channel the job was started through
   * @param request the job's route and what it was opened from
   * @return the flight
   * @throws TradeRouteProblemException when the member has no such route, the route has a single
   *     stop, or a flight runs that the request does not name
   */
  @NotNull
  @Transactional
  public MemberFlight start(@NotNull JobOwner owner, @NotNull FlightStartRequest request) {
    UUID memberId = owner.memberId();
    JobRoute found = computed.read(new RouteBase(request.jobId(), request.routeIndex()), owner);
    if (found.route().ownStops().size() < RouteRequestLimits.MIN_STOPS) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_STOPS_INVALID, "error.traderoute.flight.stops");
    }
    Source source = sourceOf(memberId, request);
    repository.lockStart(memberId);
    repository.lockByUserId(memberId).ifPresent(running -> replace(running, request));
    return views.of(flights.start(flightOf(found, memberId, source), owner), null);
  }

  private void replace(@NotNull Flight running, @NotNull FlightStartRequest request) {
    if (!running.getId().equals(request.replacesFlightId())) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_RUNNING, "error.traderoute.flight.running");
    }
    ending.end(flights.loaded(running), FlightOutcome.ABANDONED);
  }

  /** Finds what the flight was opened from; a route the member cannot read answers like none. */
  @NotNull
  private Source sourceOf(@NotNull UUID memberId, @NotNull FlightStartRequest request) {
    if (request.savedRouteId() != null) {
      return new Source(
          FlightSourceKind.SAVED,
          request.savedRouteId(),
          saved.content(memberId, request.savedRouteId()).summary().name());
    }
    if (request.unitRouteId() != null) {
      return new Source(
          FlightSourceKind.UNIT, request.unitRouteId(), units.nameOf(request.unitRouteId()));
    }
    return new Source(
        Objects.requireNonNullElse(request.sourceKind(), FlightSourceKind.COMPUTED), null, null);
  }

  @NotNull
  private Flight flightOf(@NotNull JobRoute found, @NotNull UUID memberId, @NotNull Source source) {
    Flight flight = new Flight();
    flight.setUserId(memberId);
    flight.setSourceKind(source.kind());
    flight.setSourceId(source.id());
    flight.setSourceName(source.name());
    flight.setStartedAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
    flight.setShips(found.ships());
    flight.setPlan(new FlightPlan(found.request(), found.route(), found.dataVersion(), 0));
    flight.setPlannedProfit(found.route().profit());
    return flight;
  }

  /**
   * What a flight was opened from.
   *
   * @param kind its kind
   * @param id the stored route, or {@code null} without one
   * @param name what that route is called
   */
  private record Source(@NotNull FlightSourceKind kind, @Nullable UUID id, @Nullable String name) {}
}
