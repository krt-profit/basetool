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

import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStartRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteService;
import java.time.Clock;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Lets a member fly a computed route (REQ-TRADE-134, REQ-TRADE-135). */
@Service
@RequiredArgsConstructor
public class FlightStarting {

  private final JobRoutes computed;
  private final SavedRouteService saved;
  private final UnitRouteService units;
  private final FlightRepository repository;
  private final EndedFlightRepository history;
  private final RunningFlights flights;
  private final FlightEnding ending;
  private final FlightViews views;
  private final Clock clock;

  /**
   * Starts a flight. A running flight ends as abandoned when the request names it. A request that
   * repeats the start of the running flight changes nothing.
   *
   * @param writer the member and the channel the job was started through
   * @param request the job's route and what it was opened from
   * @return the flight with that start id
   * @throws TradeRouteProblemException when the flight with that start id has ended, the member has
   *     no such route, the route has a single stop, or a flight runs that the request does not name
   */
  @NotNull
  @Transactional
  public MemberFlight start(@NotNull FlightWriter writer, @NotNull FlightStartRequest request) {
    JobOwner owner = writer.owner();
    UUID memberId = owner.memberId();
    Flight running = lockRunning(memberId);
    Optional<MemberFlight> landed = landedOf(running, memberId, request.startId());
    if (landed.isPresent()) {
      return landed.get();
    }
    Flight flight =
        flightOf(
            computed.read(new RouteBase(request.jobId(), request.routeIndex()), owner),
            memberId,
            sourceOf(memberId, request));
    flight.setStartId(request.startId());
    flight.setStartJobId(request.jobId());
    flight.setStartRouteIndex(request.routeIndex());
    if (running != null) {
      replace(running, request);
    }
    return views.of(flights.start(flight, writer), null);
  }

  /**
   * Finds the flight a request with this start id started. No other start of the member goes on
   * until the transaction ends.
   *
   * @param memberId the member
   * @param startId the start id
   * @return the running flight, or empty when no request with that id landed
   * @throws TradeRouteProblemException when the flight with that start id has ended
   */
  @NotNull
  @Transactional(propagation = Propagation.MANDATORY)
  public Optional<MemberFlight> landed(@NotNull UUID memberId, @NotNull UUID startId) {
    return landedOf(lockRunning(memberId), memberId, startId);
  }

  @Nullable
  private Flight lockRunning(@NotNull UUID memberId) {
    repository.lockStart(memberId);
    return repository.lockByUserId(memberId).orElse(null);
  }

  @NotNull
  private Optional<MemberFlight> landedOf(
      @Nullable Flight running, @NotNull UUID memberId, @NotNull UUID startId) {
    if (running != null && startId.equals(running.getStartId())) {
      return Optional.of(views.of(flights.loaded(running), null));
    }
    if (history.existsByUserIdAndStartId(memberId, startId)) {
      throw RunningFlights.startUsed();
    }
    return Optional.empty();
  }

  private void replace(@NotNull Flight running, @NotNull FlightStartRequest request) {
    if (!running.getId().equals(request.replacesFlightId())) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_RUNNING, "error.traderoute.flight.running");
    }
    ending.end(flights.loaded(running), FlightEnd.ABANDONED, running.pilotId());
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
      String _ = Entities.require(units.nameOf(request.unitRouteId()), "Unit route not found");
      return new Source(FlightSourceKind.UNIT, request.unitRouteId(), null);
    }
    return new Source(
        Objects.requireNonNullElse(request.sourceKind(), FlightSourceKind.COMPUTED), null, null);
  }

  /**
   * A route of a mission counts with the ships of others, whose loadouts the member may not keep.
   */
  @NotNull
  private Flight flightOf(@NotNull JobRoute found, @NotNull UUID memberId, @NotNull Source source) {
    RouteContent kept =
        new RouteContent(found.request(), found.ships(), found.route(), found.dataVersion())
            .withoutForeignLoadouts();
    Flight flight =
        Flight.of(
            kept.getRequest(),
            kept.getShips(),
            found.route(),
            found.dataVersion(),
            clock.instant());
    flight.setUserId(memberId);
    flight.setSourceKind(source.kind());
    flight.setSourceId(source.id());
    flight.setSourceName(source.name());
    return flight;
  }

  /**
   * What a flight was opened from.
   *
   * @param kind its kind
   * @param id the stored route, or {@code null} without one
   * @param name what the member's saved route is called, or {@code null} for any other source
   */
  private record Source(@NotNull FlightSourceKind kind, @Nullable UUID id, @Nullable String name) {}
}
