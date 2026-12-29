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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteMission;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatedRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteData;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDataSource;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.deviation.MarketToday;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.deviation.RouteDeviations;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FleetFlights;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownUnit;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Shows a mission's routes to its readers (REQ-TRADE-100, REQ-TRADE-104). The marks compare the
 * stored plan with today's fleet and prices until the mission is over (REQ-TRADE-197); reading
 * writes nothing.
 */
@Service
@RequiredArgsConstructor
public class MissionRouteViews {

  private final MissionRouteRepository routes;
  private final MissionRouteBoard missions;
  private final FleetBoards fleets;
  private final ShipTypeRepository shipTypes;
  private final RouteDataSource source;
  private final RouteDeviations deviations;
  private final Clock clock;
  private final FleetFlights flights;
  private final MissionFlyers flyers;

  /**
   * Lists a mission's routes without their stops.
   *
   * @param missionId the mission
   * @return the routes in their order with the units and their chains
   * @throws org.springframework.security.access.AccessDeniedException when the caller may not see
   *     the mission
   */
  @NotNull
  public MissionRoutesResponse list(@NotNull UUID missionId) {
    RouteMission mission = missions.readable(missionId);
    List<MissionRoute> present = routes.findByMissionIdOrderByOrderIndexAscIdAsc(missionId);
    FleetBoard board = fleets.read(missionId);
    RouteData data = source.current();
    return new MissionRoutesResponse(
        mission.routesVersion(),
        MissionRouteService.MAX_PER_MISSION,
        mission.manageable(),
        mission.finished(),
        board.ships().stream().map(ship -> MissionFleetUnit.of(ship, mission.loadouts())).toList(),
        summaries(present, board, data, mission),
        RouteChains.of(present, data.geometry()));
  }

  /**
   * Shows one route with its stored plan, which carries today's ratings (REQ-TRADE-131) and none
   * once the mission is over (REQ-TRADE-197).
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the route
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the mission has no
   *     such route
   */
  @NotNull
  public MissionRouteDetail read(@NotNull UUID missionId, @NotNull UUID routeId) {
    RouteMission mission = missions.readable(missionId);
    MissionRoute route =
        Entities.require(
            routes.findByIdAndMissionId(routeId, missionId), "Mission route not found");
    RouteData data = source.current();
    FleetBoard board = fleets.read(missionId);
    RouteRatings ratings = mission.finished() ? RouteRatings.NONE : data.ratings();
    return new MissionRouteDetail(
        summaries(List.of(route), board, data, mission).getFirst(),
        RatedRoutes.of(route.getContent(), data.catalogue().terminals(), ratings)
            .toldWith(told(route, board, mission)),
        route.getContent().getRequest().maxStops(),
        mission.finished());
  }

  @NotNull
  private List<MissionRouteSummary> summaries(
      @NotNull List<MissionRoute> shown,
      @NotNull FleetBoard board,
      @NotNull RouteData data,
      @NotNull RouteMission mission) {
    Map<UUID, ShipType> types =
        shipTypes
            .findAllById(
                shown.stream()
                    .flatMap(route -> route.getContent().getShips().stream())
                    .map(RouteJobShip::shipTypeId)
                    .collect(Collectors.toSet()))
            .stream()
            .collect(Collectors.toMap(ShipType::getId, Function.identity()));
    MarketToday market = MarketToday.ofEveryOffer(data, clock.instant());
    Map<UUID, List<FlownUnit>> flown =
        flights.flown(shown.stream().map(MissionRoute::getId).toList());
    MissionFlyer caller = flyers.caller(mission);
    return shown.stream()
        .map(route ->
            summary(
                route,
                ships(route, board, types, mission),
                mission.finished()
                    ? null
                    : deviations.largestPriceChange(route.getContent().getRoute(), market),
                flown.containsKey(route.getId()),
                caller.flies(flown.getOrDefault(route.getId(), route.flyingUnits()))))
        .toList();
  }

  @NotNull
  private static MissionRouteSummary summary(
      @NotNull MissionRoute route,
      @NotNull List<MissionRouteShip> ships,
      @Nullable BigDecimal priceChange,
      boolean flown,
      boolean flies) {
    RouteContent plan = route.getContent();
    return new MissionRouteSummary(
        Objects.requireNonNull(route.getId()),
        route.getName(),
        route.getNote(),
        plan.getTitle(),
        plan.getStopCount(),
        plan.getProfit(),
        plan.getSeconds(),
        plan.getProfitPerHour(),
        plan.getCautiousProfit(),
        plan.getCautiousProfitPerHour(),
        route.getSnapshotAt(),
        Objects.requireNonNull(plan.getRequest().stopTimes()),
        !route.getFleet().isEmpty(),
        ships.stream().anyMatch(ship -> !ship.changes().isEmpty()),
        ships,
        priceChange,
        route.getLabelVersion(),
        route.getContentVersion(),
        flown,
        flies);
  }

  @NotNull
  private static List<MissionRouteShip> ships(
      @NotNull MissionRoute route,
      @NotNull FleetBoard board,
      @NotNull Map<UUID, ShipType> types,
      @NotNull RouteMission mission) {
    RouteContent plan = route.getContent();
    List<FleetMember> fleet = route.getFleet();
    List<RouteShipEntry> entries = plan.getRequest().entryPerShip();
    List<RouteJobShip> told = told(route, board, mission);
    return IntStream.range(0, plan.getShips().size())
        .mapToObj(position -> {
          RouteJobShip planned = plan.getShips().get(position);
          return ship(
              planned,
              told.get(position).values().drive(),
              entries.get(position),
              fleet.isEmpty() ? null : fleet.get(position),
              board,
              types.get(planned.shipTypeId()),
              mission);
        })
        .toList();
  }

  /** Lists the ships of a route's plan as the reader may see them. */
  @NotNull
  private static List<RouteJobShip> told(
      @NotNull MissionRoute route, @NotNull FleetBoard board, @NotNull RouteMission mission) {
    RouteContent plan = route.getContent();
    return board
        .concealed(route.loadoutDrives(), route.flyingUnits(), mission.loadouts())
        .without(plan.getRequest(), plan.getShips());
  }

  @NotNull
  private static MissionRouteShip ship(
      @NotNull RouteJobShip planned,
      @Nullable RouteShipDrive drive,
      @NotNull RouteShipEntry entry,
      @Nullable FleetMember member,
      @NotNull FleetBoard board,
      @Nullable ShipType type,
      @NotNull RouteMission mission) {
    FleetShip today = member == null ? null : board.find(member.unitId()).orElse(null);
    boolean shown = member == null || board.showsLoadoutOf(member.flown(), mission.loadouts());
    return new MissionRouteShip(
        planned.shipTypeId(),
        type == null ? null : type.getName(),
        type == null ? null : type.getNameDe(),
        member == null ? null : member.unitId(),
        member == null ? null : nameOf(member, mission.finished() ? null : today),
        today != null && today.unit().aboard(),
        entry.startingCapital(),
        entry.reservedScu(),
        planned.plannedScu(),
        planned.values().scuEstimated(),
        entry.quantumDriveId(),
        drive,
        member == null || mission.finished() ? Set.of() : changes(planned, member, today, shown));
  }

  /** Names a unit as the crew board does today, or as the plan does without a ship to compare. */
  @NotNull
  private static String nameOf(@NotNull FleetMember member, @Nullable FleetShip today) {
    return today == null ? member.unitName() : today.unit().name();
  }

  @NotNull
  private static Set<FleetChange> changes(
      @NotNull RouteJobShip planned,
      @NotNull FleetMember member,
      @Nullable FleetShip today,
      boolean isLoadoutShown) {
    if (today == null) {
      return Set.of(FleetChange.UNIT_GONE);
    }
    if (today.unit().shipTypeId() == null) {
      return Set.of(FleetChange.SHIP_REMOVED);
    }
    if (!planned.shipTypeId().equals(today.unit().shipTypeId())
        || !member.flown().flies(today.hangarShipId())) {
      return Set.of(FleetChange.SHIP_SWAPPED);
    }
    Set<FleetChange> changes = EnumSet.noneOf(FleetChange.class);
    if (!today.holdsLike(planned.values())) {
      changes.add(FleetChange.CAPACITY_CHANGED);
    }
    if (isLoadoutShown && member.fliesLoadoutDrive() && !today.fliesLike(planned.values())) {
      changes.add(FleetChange.DRIVE_CHANGED);
    }
    return Set.copyOf(changes);
  }
}
