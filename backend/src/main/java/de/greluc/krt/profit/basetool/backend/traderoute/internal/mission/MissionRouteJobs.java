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
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutReach;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteMission;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteStopTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteEcho;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteEdits;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteReopening;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.StoredRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteSearches;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDriveQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Starts the computations of a mission's routes; none of them stores anything (REQ-TRADE-099 to
 * REQ-TRADE-101). A caller who may not see the loadouts gets no drive of one, and no job a plan
 * could be stored from (REQ-TRADE-104).
 */
@Service
@RequiredArgsConstructor
public class MissionRouteJobs {

  private final MissionRouteRepository routes;
  private final MissionRouteBoard missions;
  private final FleetBoards fleets;
  private final RouteReopening reopening;
  private final RouteSearches searches;
  private final RouteEdits edits;
  private final ShipDrives shipDrives;

  /**
   * Plans a mission route on today's data with today's fleet and compares it with the stored plan.
   *
   * @param reader the caller and the channel the job is started through
   * @param missionId the mission
   * @param routeId the route
   * @return the job
   * @throws TradeRouteProblemException when the mission is over, the caller's budget is used up or
   *     the fast lane has no room
   */
  @NotNull
  public RouteJob open(@NotNull JobOwner reader, @NotNull UUID missionId, @NotNull UUID routeId) {
    RouteMission mission = MissionRouteFreeze.requireOpen(missions.readable(missionId));
    MissionRoute route = require(missionId, routeId);
    FleetBoard board = fleets.read(missionId);
    return replan(
        reader,
        mission,
        shown(route, board, mission.loadouts()),
        fleetToday(route, board, mission.loadouts()),
        stopTimesOf(route));
  }

  /**
   * Plans a mission route with another fleet or other stop times.
   *
   * @param manager the caller, who manages the mission, and the channel
   * @param missionId the mission
   * @param routeId the route
   * @param request the fleet and the stop times
   * @return the job
   * @throws TradeRouteProblemException when a unit cannot join the fleet, or as for {@link #open}
   */
  @NotNull
  public RouteJob plan(
      @NotNull JobOwner manager,
      @NotNull UUID missionId,
      @NotNull UUID routeId,
      @NotNull MissionRoutePlanRequest request) {
    RouteMission mission = MissionRouteFreeze.requireOpen(missions.manageable(missionId));
    MissionRoute route = require(missionId, routeId);
    FleetBoard board = fleets.read(missionId);
    return replan(
        manager,
        mission,
        shown(route, board, mission.loadouts()),
        request.fleet() == null
            ? fleetToday(route, board, mission.loadouts())
            : fleetOf(request.fleet(), board, mission.loadouts()),
        request.stopTimes() == null ? stopTimesOf(route) : request.stopTimes());
  }

  /**
   * Plans a mission route for a caller who takes a copy of it along. For one who may not see the
   * loadout of a ship it flies its type's own drive (REQ-TRADE-105). A copy out of a mission that
   * is over flies the ships of the stored plan (REQ-TRADE-197).
   *
   * @param reader the caller and the channel the job is started through
   * @param missionId the mission
   * @param routeId the route
   * @return a job the caller's own route can be made from
   * @throws TradeRouteProblemException when the caller's budget is used up or the fast lane has no
   *     room
   */
  @NotNull
  public RouteJob copy(@NotNull JobOwner reader, @NotNull UUID missionId, @NotNull UUID routeId) {
    RouteMission mission = missions.readable(missionId);
    MissionRoute route = require(missionId, routeId);
    FleetBoard board = fleets.read(missionId);
    Fleet fleet =
        mission.finished()
            ? storedFleet(route, board, mission.loadouts())
            : fleetToday(route, board, mission.loadouts());
    List<RouteShipEntry> ships = withTypeDrives(fleet);
    return reopening
        .reopen(
            shown(route, board, mission.loadouts()).flownBy(ships, stopTimesOf(route)),
            reader,
            RouteEcho.FULL)
        .job();
  }

  /**
   * Searches the best routes for a fleet of the mission, around the pinned stops of a route if
   * there are any.
   *
   * @param manager the caller, who manages the mission, and the channel
   * @param missionId the mission
   * @param request the fleet, the route whose request counts and its pinned stops
   * @return the job
   * @throws TradeRouteProblemException when the mission is over, a unit cannot join the fleet, a
   *     pinned terminal is no stop of the route or the search is refused
   */
  @NotNull
  public RouteJob search(
      @NotNull JobOwner manager,
      @NotNull UUID missionId,
      @NotNull MissionRouteSearchRequest request) {
    RouteMission mission = MissionRouteFreeze.requireOpen(missions.manageable(missionId));
    Fleet fleet = fleetOf(request.fleet(), fleets.read(missionId), mission.loadouts());
    List<RouteShipEntry> ships = withTypeDrives(fleet);
    if (request.routeId() == null) {
      return searches.search(RouteRequest.fresh(ships), manager);
    }
    RouteContent stored = require(missionId, request.routeId()).getContent();
    RouteRequest asked = stored.getRequest().withShips(ships);
    if (request.pinnedTerminalIds().isEmpty()) {
      return searches.search(asked, manager);
    }
    requireStops(request.pinnedTerminalIds(), stored.getRoute());
    return edits.optimise(asked, stored.getRoute(), request.pinnedTerminalIds(), manager);
  }

  private static void requireStops(@NotNull Set<UUID> pinned, @NotNull TradeRoute route) {
    Set<UUID> stops =
        route.ownStops().stream().map(TradeRouteStop::terminalId).collect(Collectors.toSet());
    pinned.stream()
        .filter(terminal -> !stops.contains(terminal))
        .findFirst()
        .ifPresent(terminal -> {
          throw TradeRouteProblemException.unknownReference(
              "error.traderoute.unknown.terminal", "/pinnedTerminalIds", terminal);
        });
  }

  @NotNull
  private MissionRoute require(@NotNull UUID missionId, @NotNull UUID routeId) {
    return Entities.require(
        routes.findByIdAndMissionId(routeId, missionId), "Mission route not found");
  }

  @NotNull
  private RouteJob replan(
      @NotNull JobOwner owner,
      @NotNull RouteMission mission,
      @NotNull ShownPlan plan,
      @NotNull Fleet fleet,
      @NotNull RouteStopTimes stopTimes) {
    return reopening
        .reopen(
            plan.flownBy(fleet.entries(), stopTimes),
            owner,
            mission.loadouts() == LoadoutReach.OWN || !fleet.concealed().isEmpty()
                ? new RouteEcho(RouteJobKind.CHECK, fleet.concealed())
                : RouteEcho.FULL)
        .job();
  }

  /** Leaves out the loadouts' drives of the stored plan that the caller may not see. */
  @NotNull
  private static ShownPlan shown(
      @NotNull MissionRoute route, @NotNull FleetBoard board, @NotNull LoadoutReach reach) {
    List<RouteJobShip> ships = route.getContent().getShips();
    List<FleetMember> fleet = route.getFleet();
    return new ShownPlan(
        route,
        IntStream.range(0, ships.size())
            .mapToObj(position ->
                position < fleet.size()
                        && fleet.get(position).fliesLoadoutDrive()
                        && !board.showsLoadoutOf(fleet.get(position), reach)
                    ? ships.get(position).withoutDrive()
                    : ships.get(position))
            .toList());
  }

  @NotNull
  private static RouteStopTimes stopTimesOf(@NotNull MissionRoute route) {
    return Objects.requireNonNull(route.getContent().getRequest().stopTimes());
  }

  /** Takes the ships the stored plan counts with. */
  @NotNull
  private static Fleet storedFleet(
      @NotNull MissionRoute route, @NotNull FleetBoard board, @NotNull LoadoutReach reach) {
    return new Fleet(
        route.getContent().getRequest().ships(),
        positions(
            route.getFleet().stream()
                .map(
                    member -> member.hangarShipId() != null && !board.showsLoadoutOf(member, reach))
                .toList()));
  }

  /** Takes the members that still have a ship; without one the ships of the stored plan fly. */
  @NotNull
  private static Fleet fleetToday(
      @NotNull MissionRoute route, @NotNull FleetBoard board, @NotNull LoadoutReach reach) {
    List<FleetBoard.Flown> flown = board.flownBy(route.getFleet());
    if (flown.isEmpty()) {
      return storedFleet(route, board, reach);
    }
    return new Fleet(
        flown.stream()
            .map(pair ->
                pair.ship()
                    .entry(
                        pair.member().startingCapital(),
                        pair.member().reservedScu(),
                        pair.member().quantumDriveId()))
            .toList(),
        positions(flown.stream().map(pair -> conceals(pair.ship(), reach)).toList()));
  }

  @NotNull
  private static Fleet fleetOf(
      @NotNull List<MissionFleetEntry> asked,
      @NotNull FleetBoard board,
      @NotNull LoadoutReach reach) {
    List<FleetShip> ships =
        IntStream.range(0, asked.size())
            .mapToObj(index -> joining(asked.get(index).unitId(), index, board, reach))
            .toList();
    return new Fleet(
        IntStream.range(0, asked.size())
            .mapToObj(index -> {
              MissionFleetEntry entry = asked.get(index);
              return ships
                  .get(index)
                  .entry(entry.startingCapital(), entry.reservedScu(), entry.quantumDriveId());
            })
            .toList(),
        positions(ships.stream().map(ship -> conceals(ship, reach)).toList()));
  }

  private static boolean conceals(@NotNull FleetShip ship, @NotNull LoadoutReach reach) {
    return ship.hangarShipId() != null && !ship.unit().showsLoadoutTo(reach);
  }

  @NotNull
  private static FleetShip joining(
      @NotNull UUID unitId, int index, @NotNull FleetBoard board, @NotNull LoadoutReach reach) {
    FleetShip ship =
        board
            .find(unitId)
            .orElseThrow(() ->
                TradeRouteProblemException.unknownReference(
                    "error.traderoute.unknown.missionUnit", "/fleet/" + index + "/unitId", unitId));
    if (ship.obstacle() != null) {
      FleetObstacle told = ship.obstacle().toldTo(ship.unit().showsLoadoutTo(reach));
      throw TradeRouteProblemException.ship(told.getProblemCode(), told.getMessageKey(), index);
    }
    return ship;
  }

  @NotNull
  private static Set<Integer> positions(@NotNull List<Boolean> wanted) {
    return IntStream.range(0, wanted.size())
        .filter(wanted::get)
        .boxed()
        .collect(Collectors.toUnmodifiableSet());
  }

  /** Lets each ship whose loadout the caller may not see fly its type's own drive. */
  @NotNull
  private List<RouteShipEntry> withTypeDrives(@NotNull Fleet fleet) {
    List<RouteShipEntry> entries = fleet.entries();
    if (fleet.concealed().isEmpty()) {
      return entries;
    }
    List<ShipDrive> drives =
        shipDrives.effectiveOf(
            entries.stream()
                .map(entry ->
                    new ShipDriveQuery(Objects.requireNonNull(entry.shipTypeId()), null, null))
                .toList());
    return IntStream.range(0, entries.size())
        .mapToObj(position -> {
          RouteShipEntry entry = entries.get(position);
          RouteShipValues values = entry.values();
          return values == null || !fleet.concealed().contains(position)
              ? entry
              : entry.withValues(values.withDrive(known(drives.get(position))));
        })
        .toList();
  }

  @Nullable
  private static RouteShipDrive known(@NotNull ShipDrive drive) {
    return drive instanceof ShipDrive.Known known ? RouteShipDrive.of(known) : null;
  }

  /**
   * The ships a mission route is computed with.
   *
   * @param entries one entry per ship
   * @param concealed the positions of the ships that count with a loadout the caller may not see
   */
  private record Fleet(@NotNull List<RouteShipEntry> entries, @NotNull Set<Integer> concealed) {}

  /**
   * A stored plan as the caller may see it.
   *
   * @param route the mission route
   * @param ships the ships of its plan, without the drives the caller may not see
   */
  private record ShownPlan(@NotNull MissionRoute route, @NotNull List<RouteJobShip> ships) {

    /** Pairs the ships to fly today with the plan they are compared with. */
    @NotNull
    StoredRoute flownBy(@NotNull List<RouteShipEntry> today, @NotNull RouteStopTimes stopTimes) {
      RouteContent plan = route.getContent();
      return new StoredRoute(
          Objects.requireNonNull(route.getId()),
          route.getContentVersion(),
          new RouteContent(
              plan.getRequest().withShips(today).withStopTimes(stopTimes),
              ships,
              plan.getRoute(),
              plan.getDataVersion()));
    }
  }
}
