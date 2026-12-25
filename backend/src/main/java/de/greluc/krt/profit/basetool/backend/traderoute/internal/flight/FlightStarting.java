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
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lets a member fly a computed route (REQ-TRADE-134, REQ-TRADE-135). */
@Service
@RequiredArgsConstructor
public class FlightStarting {

  private final JobRoutes computed;
  private final SavedRouteService saved;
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
    if (request.savedRouteId() != null) {
      saved.read(memberId, request.savedRouteId());
    }
    repository.lockStart(memberId);
    repository.findByUserId(memberId).ifPresent(running -> replace(running, owner, request));
    return views.of(flights.start(flightOf(found, memberId, request), owner), null);
  }

  private void replace(
      @NotNull Flight running, @NotNull JobOwner owner, @NotNull FlightStartRequest request) {
    if (!running.getId().equals(request.replacesFlightId())) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_RUNNING, "error.traderoute.flight.running");
    }
    ending.end(flights.lock(running.getId(), owner.memberId()), FlightOutcome.ABANDONED);
  }

  @NotNull
  private Flight flightOf(
      @NotNull JobRoute found, @NotNull UUID memberId, @NotNull FlightStartRequest request) {
    Flight flight = new Flight();
    flight.setUserId(memberId);
    flight.setSourceKind(
        Objects.requireNonNullElse(request.sourceKind(), FlightSourceKind.COMPUTED));
    flight.setSourceId(request.savedRouteId());
    flight.setStartedAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
    flight.setShips(found.ships());
    flight.setPlan(new FlightPlan(found.request(), found.route(), found.dataVersion()));
    flight.setPlannedProfit(found.route().profit());
    return flight;
  }
}
