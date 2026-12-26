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
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryLine;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The flights of mission routes (REQ-TRADE-136, REQ-TRADE-152). Who may see or start one is up to
 * the caller; every other write goes the way of a member's own flight.
 */
@Service
@RequiredArgsConstructor
public class FleetFlights {

  private final FlightRepository repository;
  private final EndedFlightRepository history;
  private final RunningFlights flights;
  private final FlightEnding ending;
  private final FlightViews views;
  private final Clock clock;

  /**
   * Shows the flight of a mission route.
   *
   * @param routeId the mission route
   * @return the flight, or nothing while none runs
   */
  @NotNull
  @Transactional(readOnly = true)
  public Optional<MemberFlight> running(@NotNull UUID routeId) {
    return repository
        .findByMissionRouteId(routeId)
        .map(flight -> views.of(flights.loaded(flight), null));
  }

  /**
   * Starts the flight of a mission route the caller has locked and that is not flown.
   *
   * @param owner who starts it
   * @param routeId the mission route
   * @param startId the id of the request
   * @param plan its stored plan
   * @param fleet the units that fly, in the order of the plan's ships
   * @return the flight
   * @throws TradeRouteProblemException when the flight with that start id has ended or the plan has
   *     a single stop
   */
  @NotNull
  @Transactional(propagation = Propagation.MANDATORY)
  public MemberFlight start(
      @NotNull JobOwner owner,
      @NotNull UUID routeId,
      @NotNull UUID startId,
      @NotNull RouteContent plan,
      @NotNull List<FlownUnit> fleet) {
    if (history.existsByMissionRouteIdAndStartId(routeId, startId)) {
      throw RunningFlights.startUsed();
    }
    Flight flight =
        Flight.of(
            plan.getRequest(),
            plan.getShips(),
            plan.getRoute(),
            plan.getDataVersion(),
            clock.instant());
    flight.setMissionRouteId(routeId);
    flight.setStartId(startId);
    flight.setFleet(List.copyOf(fleet));
    flight.setSourceKind(FlightSourceKind.MISSION);
    return views.of(flights.start(flight, FlightWriter.of(owner)), null);
  }

  /**
   * Tells which mission routes are flown and by whom.
   *
   * @param routeIds the routes asked for
   * @return the units that fly, for each route with a running flight
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public Map<UUID, List<FlownUnit>> flown(@NotNull Collection<UUID> routeIds) {
    return routeIds.isEmpty()
        ? Map.of()
        : repository.findFlown(routeIds).stream()
            .collect(Collectors.toUnmodifiableMap(FlownFleet::routeId, FlownFleet::fleet));
  }

  /**
   * Reads who flies a mission route for its write-back and keeps the flight as it is until the
   * transaction ends.
   *
   * @param routeId the mission route it has to belong to
   * @param source the flight and the counter the caller sees
   * @param owner who asks
   * @return the units, in the order of its ships
   * @throws TradeRouteProblemException when the mission route has no such flight
   */
  @NotNull
  @Transactional(propagation = Propagation.MANDATORY)
  @Unmodifiable
  public List<FlownUnit> lockFleet(
      @NotNull UUID routeId, @NotNull RouteBase source, @NotNull JobOwner owner) {
    Flight flight = flights.lock(Objects.requireNonNull(source.flightId()), owner).flight();
    if (!routeId.equals(flight.getMissionRouteId())) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_BASE_NOT_USABLE, "error.traderoute.edit.base");
    }
    flights.requireCurrent(flight, Objects.requireNonNull(source.routeCounter()));
    return List.copyOf(flight.getFleet());
  }

  /**
   * Tells who flies, for every running mission flight.
   *
   * @return one entry for each flown mission route
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<FlownFleet> fleets() {
    return List.copyOf(repository.findAllFlown());
  }

  /**
   * Forgets hangar ships in the flight of a mission route the caller has locked. The flight goes on
   * unchanged and does not count as written to.
   *
   * @param routeId the mission route
   * @param gone the ships that left the hangar
   * @return whether the flight named one of them
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public boolean forgetShips(@NotNull UUID routeId, @NotNull Set<UUID> gone) {
    return repository.lockAllOfRoutes(List.of(routeId)).stream()
            .filter(flight -> {
              List<FlownUnit> kept =
                  flight.getFleet().stream().map(unit -> unit.without(gone)).toList();
              return !kept.equals(flight.getFleet())
                  && repository.replaceFleet(flight.getId(), kept) > 0;
            })
            .count()
        > 0;
  }

  /**
   * Ends the flights of mission routes the caller has locked, since their mission is over.
   *
   * @param routeIds the routes
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void endWithMission(@NotNull Collection<UUID> routeIds) {
    if (!routeIds.isEmpty()) {
      repository
          .lockAllOfRoutes(routeIds)
          .forEach(flight -> ending.end(flights.loaded(flight), FlightEnd.MISSION_ENDED, null));
    }
  }

  /**
   * Lists the ended flights of a mission route, the latest first.
   *
   * @param routeId the mission route
   * @return the entries without their routes
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<FlightHistoryLine> ended(@NotNull UUID routeId) {
    return List.copyOf(history.findMissionLines(routeId));
  }

  /**
   * Shows an ended flight of a mission route. It names no drive that came from a loadout.
   *
   * @param routeId the mission route
   * @param entryId the entry
   * @return the entry with its route and trades
   */
  @NotNull
  @Transactional(readOnly = true)
  public FlightHistoryDetail ended(@NotNull UUID routeId, @NotNull UUID entryId) {
    return FlightHistory.detailOf(
        Entities.require(history.findByIdAndMissionRouteId(entryId, routeId), "Flight not found"));
  }
}
