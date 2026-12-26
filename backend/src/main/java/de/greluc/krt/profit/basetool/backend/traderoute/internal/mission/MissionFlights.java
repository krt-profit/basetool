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

import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionEndObserver;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteMission;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryLine;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FleetFlights;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownUnit;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.MissionFlightDesk;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Starts the flights of a mission's routes, shows them to its readers and ends them with the
 * mission (REQ-TRADE-136, REQ-TRADE-137, REQ-TRADE-152). Whoever starts or ends one locks the
 * mission route first, then the flight.
 */
@Service
@RequiredArgsConstructor
public class MissionFlights implements MissionEndObserver {

  private static final String NOT_FOUND = "Mission route not found";

  private final MissionRouteRepository routes;
  private final MissionRouteBoard missions;
  private final MissionFlightDesk desk;
  private final FleetFlights flights;

  /**
   * Lets the fleet of a mission route fly its stored plan, or shows the flight that runs already.
   *
   * @param owner who starts it
   * @param missionId the mission
   * @param routeId the route
   * @param startId the id of the request
   * @return the flight
   * @throws org.springframework.security.access.AccessDeniedException when the caller neither
   *     belongs to the fleet's crews nor manages the mission
   * @throws TradeRouteProblemException when the mission is over, the flight with that start id has
   *     ended or the plan has a single stop
   */
  @NotNull
  @Transactional
  public MemberFlight start(
      @NotNull JobOwner owner,
      @NotNull UUID missionId,
      @NotNull UUID routeId,
      @NotNull UUID startId) {
    Optional<MissionRoute> locked = routes.lock(routeId, missionId);
    RouteMission mission = missions.readable(missionId);
    MissionRoute route = Entities.require(locked, NOT_FOUND);
    return flights.running(routeId).orElseGet(() -> started(owner, mission, route, startId));
  }

  @NotNull
  private MemberFlight started(
      @NotNull JobOwner owner,
      @NotNull RouteMission mission,
      @NotNull MissionRoute route,
      @NotNull UUID startId) {
    UUID routeId = route.getId();
    List<FlownUnit> fleet = route.flyingUnits();
    desk.requireFlyer(routeId, fleet, owner.memberId());
    if (mission.finished()) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_BASE_NOT_USABLE, "error.traderoute.mission.over");
    }
    return flights.start(owner, routeId, startId, route.getContent(), fleet);
  }

  /**
   * Shows the flight of a mission route to a reader of the mission.
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the flight
   * @throws TradeRouteProblemException while nobody flies the route
   */
  @NotNull
  @Transactional(readOnly = true)
  public MemberFlight show(@NotNull UUID missionId, @NotNull UUID routeId) {
    requireReadable(missionId, routeId);
    return flights
        .running(routeId)
        .orElseThrow(() ->
            new TradeRouteProblemException(
                TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT, "error.traderoute.mission.noFlight"));
  }

  /**
   * Lists the ended flights of a mission route for a reader of the mission.
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the entries, the latest first
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<FlightHistoryLine> ended(@NotNull UUID missionId, @NotNull UUID routeId) {
    requireReadable(missionId, routeId);
    return flights.ended(routeId);
  }

  /**
   * Shows an ended flight of a mission route to a reader of the mission.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param entryId the entry
   * @return the entry with its route and trades
   */
  @NotNull
  @Transactional(readOnly = true)
  public FlightHistoryDetail ended(
      @NotNull UUID missionId, @NotNull UUID routeId, @NotNull UUID entryId) {
    requireReadable(missionId, routeId);
    return flights.ended(routeId, entryId);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void missionEnded(@NotNull UUID missionId) {
    flights.endWithMission(routes.lockAll(missionId).stream().map(MissionRoute::getId).toList());
  }

  private void requireReadable(@NotNull UUID missionId, @NotNull UUID routeId) {
    missions.readable(missionId);
    Entities.require(routes.findByIdAndMissionId(routeId, missionId), NOT_FOUND);
  }
}
