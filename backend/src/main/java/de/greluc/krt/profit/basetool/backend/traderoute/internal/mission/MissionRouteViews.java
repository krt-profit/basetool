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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteData;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDataSource;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.deviation.MarketToday;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.deviation.RouteDeviations;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.Collections;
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
        board.ships().stream()
            .map(ship -> MissionFleetUnit.of(ship, mission.seesEquipment()))
            .toList(),
        summaries(present, board, data, mission),
        RouteChains.of(present, data.geometry()));
  }

  /**
   * Shows one route with its stored plan.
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
    return new MissionRouteDetail(
        summaries(List.of(route), fleets.read(missionId), source.current(), mission).getFirst(),
        route.getContent().getRoute());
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
    return shown.stream()
        .map(route ->
            summary(
                route,
                ships(route, board, types, mission),
                mission.finished()
                    ? null
                    : deviations.largestPriceChange(route.getContent().getRoute(), market)))
        .toList();
  }

  @NotNull
  private static MissionRouteSummary summary(
      @NotNull MissionRoute route,
      @NotNull List<MissionRouteShip> ships,
      @Nullable BigDecimal priceChange) {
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
        route.getSnapshotAt(),
        Objects.requireNonNull(plan.getRequest().stopTimes()),
        !route.getFleet().isEmpty(),
        ships.stream().anyMatch(ship -> !ship.changes().isEmpty()),
        ships,
        priceChange,
        route.getLabelVersion(),
        route.getContentVersion());
  }

  @NotNull
  private static List<MissionRouteShip> ships(
      @NotNull MissionRoute route,
      @NotNull FleetBoard board,
      @NotNull Map<UUID, ShipType> types,
      @NotNull RouteMission mission) {
    RouteContent plan = route.getContent();
    List<FleetMember> fleet = route.getFleet();
    List<RouteShipEntry> entries =
        plan.getRequest().ships().stream()
            .flatMap(entry -> Collections.nCopies(entry.ships(), entry).stream())
            .toList();
    return IntStream.range(0, plan.getShips().size())
        .mapToObj(position -> {
          RouteJobShip planned = plan.getShips().get(position);
          return ship(
              planned,
              entries.get(position),
              fleet.isEmpty() ? null : fleet.get(position),
              board,
              types.get(planned.shipTypeId()),
              mission);
        })
        .toList();
  }

  @NotNull
  private static MissionRouteShip ship(
      @NotNull RouteJobShip planned,
      @NotNull RouteShipEntry entry,
      @Nullable FleetMember member,
      @NotNull FleetBoard board,
      @Nullable ShipType type,
      @NotNull RouteMission mission) {
    FleetShip today = member == null ? null : board.find(member.unitId()).orElse(null);
    boolean shown = member == null || board.showsEquipmentOf(member, mission.seesEquipment());
    boolean concealed = member != null && member.fliesLoadoutDrive() && !shown;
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
        concealed ? null : planned.values().drive(),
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
      boolean equipmentShown) {
    if (today == null) {
      return Set.of(FleetChange.UNIT_GONE);
    }
    if (today.unit().shipTypeId() == null) {
      return Set.of(FleetChange.SHIP_REMOVED);
    }
    if (!planned.shipTypeId().equals(today.unit().shipTypeId())
        || !Objects.equals(member.hangarShipId(), today.hangarShipId())) {
      return Set.of(FleetChange.SHIP_SWAPPED);
    }
    Set<FleetChange> changes = EnumSet.noneOf(FleetChange.class);
    if (!today.holdsLike(planned.values())) {
      changes.add(FleetChange.CAPACITY_CHANGED);
    }
    if (equipmentShown && member.fliesLoadoutDrive() && !today.fliesLike(planned.values())) {
      changes.add(FleetChange.DRIVE_CHANGED);
    }
    return Set.copyOf(changes);
  }
}
