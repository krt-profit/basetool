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

import de.greluc.krt.profit.basetool.backend.identity.api.UserReferenceDto;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteMission;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MissionFlightPart;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ConcealedDrives;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEvent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownUnit;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.MissionFlightDesk;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Answers {@link MissionFlightDesk} from the mission routes and their missions. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class MissionFlightDeskService implements MissionFlightDesk {

  private static final String NOT_FOUND = "Mission route not found";

  private final MissionRouteRepository routes;
  private final MissionRouteBoard missions;
  private final FleetBoards fleets;
  private final MissionFlightAudit audit;
  private final MissionFlyers flyers;

  @Override
  public void requireFlyer(
      @NotNull UUID routeId, @NotNull List<FlownUnit> fleet, @NotNull UUID memberId) {
    RouteMission mission = readable(routeId);
    if (!flyers.of(mission, memberId).flies(fleet)) {
      throw new AccessDeniedException("Caller may not fly mission route " + routeId);
    }
  }

  @Override
  public void requireManager(@NotNull UUID routeId) {
    missions.manageable(missionOf(routeId));
  }

  @Override
  public boolean flies(
      @NotNull UUID routeId, @NotNull List<FlownUnit> fleet, @NotNull UUID memberId) {
    return flyers.withoutRoles(missionOf(routeId), memberId).flies(fleet);
  }

  @Override
  public @NotNull Seat seatOf(
      @NotNull UUID routeId,
      @NotNull List<FlownUnit> fleet,
      @NotNull List<RouteJobShip> ships,
      @NotNull ConcealedDrives loadoutDrives) {
    RouteMission mission = missions.readable(missionOf(routeId));
    FleetBoard board =
        loadoutDrives.equals(ConcealedDrives.NONE)
            ? new FleetBoard(List.of())
            : fleets.read(mission.id());
    return new Seat(
        new MissionFlightPart(
            mission.id(),
            routeId,
            unitsOf(fleet),
            flyers.caller(mission).flies(fleet),
            mission.manageable()),
        shipsToday(fleet, ships, board),
        board.concealed(loadoutDrives, fleet, mission.loadouts()),
        Entities.require(routes.findName(routeId), NOT_FOUND));
  }

  @Override
  public @NotNull Map<UUID, UserReferenceDto> namesOf(@NotNull Collection<UUID> members) {
    return missions.peers(members);
  }

  @Override
  public @NotNull List<ShipToday> shipsToday(
      @NotNull UUID routeId, @NotNull List<FlownUnit> fleet, @NotNull List<RouteJobShip> ships) {
    return shipsToday(fleet, ships, fleets.read(missionOf(routeId)));
  }

  @NotNull
  @Unmodifiable
  private static List<ShipToday> shipsToday(
      @NotNull List<FlownUnit> fleet,
      @NotNull List<RouteJobShip> ships,
      @NotNull FleetBoard board) {
    return IntStream.range(0, fleet.size())
        .mapToObj(position -> today(fleet.get(position), ships.get(position), board))
        .toList();
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void happened(
      @NotNull UUID routeId,
      @NotNull UUID flightId,
      @Nullable UUID memberId,
      @NotNull FlightEvent event) {
    audit.record(missionOf(routeId), routeId, flightId, memberId, event);
  }

  /** Answers a member who may not see the mission as if its flight did not exist. */
  @NotNull
  private RouteMission readable(@NotNull UUID routeId) {
    try {
      return missions.readable(missionOf(routeId));
    } catch (AccessDeniedException _) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT, "error.traderoute.flight.none");
    }
  }

  @NotNull
  private UUID missionOf(@NotNull UUID routeId) {
    return Entities.require(routes.findMissionId(routeId), NOT_FOUND);
  }

  @NotNull
  private static List<UUID> unitsOf(@NotNull List<FlownUnit> fleet) {
    return fleet.stream().map(FlownUnit::unitId).toList();
  }

  @NotNull
  private static ShipToday today(
      @NotNull FlownUnit unit, @NotNull RouteJobShip frozen, @NotNull FleetBoard board) {
    if (!unit.withLoadout()) {
      return new ShipToday(false, false, null);
    }
    FleetShip ship = board.find(unit.unitId()).orElse(null);
    if (ship == null || !unit.flies(ship.hangarShipId())) {
      return new ShipToday(true, false, null);
    }
    RouteShipValues now = ship.values();
    boolean changed =
        now != null
            && (unit.loadoutDrive()
                ? !now.performsLike(frozen.values())
                : !ship.holdsLike(frozen.values()));
    return new ShipToday(false, changed, now);
  }
}
