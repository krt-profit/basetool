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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.MissionAuditEventType;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionPlanNotices;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteMission;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteStopTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.MemberStopOverheadsService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.SourceRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FleetFlights;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownUnit;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteLabelRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteOpening;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteService;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Writes the routes of a mission (REQ-TRADE-097 to REQ-TRADE-101). Each write needs the right to
 * manage the mission.
 */
@Service
@RequiredArgsConstructor
public class MissionRouteService {

  /** How many routes a mission holds. */
  public static final int MAX_PER_MISSION = 10;

  private static final String NOT_FOUND = "Mission route not found";
  private static final String ROUTE = "route";

  private final MissionRouteRepository routes;
  private final MissionRouteBoard missions;
  private final FleetBoards fleets;
  private final JobRoutes computed;
  private final SavedRouteService saved;
  private final UnitRouteService unitRoutes;
  private final SharedRouteOpening shared;
  private final MemberStopOverheadsService overheads;
  private final MissionRouteNotices notices;
  private final MissionPlanNotices planNotices;
  private final FleetFlights flights;
  private final SourceRoutes sources;
  private final AuditRecorder auditRecorder;
  private final TradeRouteLiveSync liveSync;
  private final TransactionTemplate transaction;
  private final Clock clock;

  /**
   * Pulls a copy of a route into a mission, at the end of its order.
   *
   * @param owner the caller and the channel a computed route was found through
   * @param missionId the mission
   * @param request the source, the label and the counter of the order
   * @return the new route's id
   * @throws org.springframework.security.access.AccessDeniedException when the caller may not
   *     manage the mission
   * @throws TradeRouteProblemException when the mission holds too many routes already, the caller
   *     has no such source or the fleet is not the one the route was computed for
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  @NotNull
  @Transactional
  public UUID add(
      @NotNull JobOwner owner,
      @NotNull UUID missionId,
      @NotNull MissionRouteCreateRequest request) {
    final RouteMission mission = missions.changeOrder(missionId, request.routesVersion());
    List<MissionRoute> present = routes.findByMissionIdOrderByOrderIndexAscIdAsc(missionId);
    if (present.size() >= MAX_PER_MISSION) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_MISSION_LIMIT_REACHED,
          "error.traderoute.mission.limit");
    }
    MissionRoute route = new MissionRoute();
    route.setMissionId(missionId);
    route.setOrderIndex(present.size());
    route.setName(request.name());
    route.setNote(request.note());
    Source source = sourceOf(owner, missionId, request);
    store(route, source.plan(), source.fleet(), owner.memberId());
    MissionRoute stored = routes.saveAndFlush(route);
    record(
        MissionAuditEventType.MISSION_ROUTE_ADDED,
        mission,
        AuditDetails.of(ROUTE, stored.getId())
            .with("source", source.kind())
            .with("stops", stored.getContent().getStopCount())
            .with("ships", stored.getContent().getShipCount()));
    return Objects.requireNonNull(stored.getId());
  }

  /**
   * Replaces the name and the note.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param request the label and the counter it is based on
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  @Transactional
  public void changeLabel(
      @NotNull UUID missionId, @NotNull UUID routeId, @NotNull SavedRouteLabelRequest request) {
    final RouteMission mission = missions.manageable(missionId);
    MissionRoute route = lock(missionId, routeId);
    OptimisticLock.checkRequired(
        route.getLabelVersion(), request.labelVersion(), MissionRoute.class, routeId);
    if (route.getName().equals(request.name()) && Objects.equals(route.getNote(), request.note())) {
      return;
    }
    route.setName(request.name());
    route.setNote(request.note());
    route.setLabelVersion(route.getLabelVersion() + 1);
    routes.saveAndFlush(route);
    record(
        MissionAuditEventType.MISSION_ROUTE_LABEL_CHANGED,
        mission,
        AuditDetails.of(ROUTE, routeId).with("version", route.getLabelVersion()));
  }

  /**
   * Replaces the stored plan by a computed one and tells the participants of the fleet before and
   * after it.
   *
   * @param owner the caller and the channel the job was started through
   * @param missionId the mission
   * @param routeId the route
   * @param request the job's route, the fleet it was computed for and the counter
   * @throws TradeRouteProblemException when the caller has no such computed route, a ship of the
   *     fleet is not the one the route was computed for, or no unit of the stored fleet has a ship
   *     any more
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  public void replaceContent(
      @NotNull JobOwner owner,
      @NotNull UUID missionId,
      @NotNull UUID routeId,
      @NotNull MissionRouteContentRequest request) {
    if (!request.source().isFlight()) {
      transaction.executeWithoutResult(_ -> {
        final RouteMission mission = missions.manageable(missionId);
        MissionRoute route = lockCurrent(missionId, routeId, request);
        replace(owner, mission, route, adoptedFromJob(owner, missionId, route, request));
      });
      return;
    }
    transaction.executeWithoutResult(_ -> {
      missions.manageable(missionId);
      fleetInFlight(owner, lockCurrent(missionId, routeId, request), request);
    });
    RouteContent flown = sources.flownContentOf(request.source(), owner);
    transaction.executeWithoutResult(_ -> {
      final RouteMission mission = missions.manageable(missionId);
      MissionRoute route = lockCurrent(missionId, routeId, request);
      replace(owner, mission, route, adoptedFromFlight(owner, route, request, flown));
    });
  }

  @NotNull
  private MissionRoute lockCurrent(
      @NotNull UUID missionId, @NotNull UUID routeId, @NotNull MissionRouteContentRequest request) {
    MissionRoute route = lock(missionId, routeId);
    OptimisticLock.checkRequired(
        route.getContentVersion(), request.contentVersion(), MissionRoute.class, routeId);
    return route;
  }

  private void replace(
      @NotNull JobOwner owner,
      @NotNull RouteMission mission,
      @NotNull MissionRoute route,
      @NotNull Adopted adopted) {
    final UUID routeId = Objects.requireNonNull(route.getId());
    final List<FleetMember> before = route.getFleet();
    final RouteContent planBefore = route.getContent();
    store(route, adopted.plan(), adopted.fleet(), owner.memberId());
    route.setContentVersion(route.getContentVersion() + 1);
    routes.saveAndFlush(route);
    if (isSameFleet(before, route.getFleet())) {
      record(
          MissionAuditEventType.MISSION_ROUTE_PLAN_UPDATED,
          mission,
          AuditDetails.of(ROUTE, routeId)
              .with("cause", PlanCause.of(adopted.kind(), planBefore, route.getContent()))
              .with("version", route.getContentVersion()));
    } else {
      record(
          MissionAuditEventType.MISSION_ROUTE_FLEET_CHANGED,
          mission,
          AuditDetails.of(ROUTE, routeId).with("fleet", described(route.getFleet())));
    }
    Set<UUID> told =
        Stream.concat(before.stream(), route.getFleet().stream())
            .map(FleetMember::unitId)
            .collect(Collectors.toUnmodifiableSet());
    if (!told.isEmpty()) {
      planNotices.planChanged(mission.id(), routeId, route.getOrderIndex() + 1, told);
    }
  }

  /** Finds the units of a stored fleet that still fly; a fleet that lost all of them is refused. */
  @NotNull
  private static List<UUID> flyingUnits(
      @NotNull List<FleetMember> fleet, @NotNull FleetBoard board) {
    List<UUID> units = board.flownBy(fleet).stream().map(flown -> flown.member().unitId()).toList();
    if (units.isEmpty() && !fleet.isEmpty()) {
      throw fleetChanged();
    }
    return units;
  }

  /**
   * Sets the order of all routes of a mission.
   *
   * @param missionId the mission
   * @param request the routes in their new order and the counter it is based on
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the order does not
   *     name each route of the mission
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  @Transactional
  public void reorder(@NotNull UUID missionId, @NotNull MissionRouteOrderRequest request) {
    final RouteMission mission = missions.changeOrder(missionId, request.routesVersion());
    Map<UUID, MissionRoute> present =
        routes.lockAll(missionId).stream()
            .collect(Collectors.toMap(MissionRoute::getId, Function.identity()));
    List<UUID> order = request.routeIds();
    Entities.require(
        present.keySet().equals(Set.copyOf(order)) ? Optional.of(order) : Optional.empty(),
        NOT_FOUND);
    for (int index = 0; index < order.size(); index++) {
      Objects.requireNonNull(present.get(order.get(index))).setOrderIndex(index);
    }
    routes.flush();
    record(
        MissionAuditEventType.MISSION_ROUTES_REORDERED,
        mission,
        AuditDetails.of(
            "routes", order.stream().map(UUID::toString).collect(Collectors.joining(","))));
  }

  /**
   * Takes a route out of its mission for good.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param routesVersion the counter of the order the caller last saw
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   * @throws TradeRouteProblemException while its fleet flies it
   */
  @Transactional
  public void remove(@NotNull UUID missionId, @NotNull UUID routeId, long routesVersion) {
    final RouteMission mission = missions.changeOrder(missionId, routesVersion);
    Map<Boolean, List<MissionRoute>> parted =
        routes.lockAll(missionId).stream()
            .collect(Collectors.partitioningBy(route -> routeId.equals(route.getId())));
    MissionRoute removed =
        Entities.require(parted.getOrDefault(true, List.of()).stream().findFirst(), NOT_FOUND);
    if (!flights.flown(List.of(routeId)).isEmpty()) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_RUNNING,
          "error.traderoute.mission.flightRunning");
    }
    routes.delete(removed);
    List<MissionRoute> rest =
        parted.getOrDefault(false, List.of()).stream()
            .sorted(Comparator.comparingInt(MissionRoute::getOrderIndex))
            .toList();
    for (int index = 0; index < rest.size(); index++) {
      rest.get(index).setOrderIndex(index);
    }
    routes.flush();
    notices.routeRemoved(missionId, routeId);
    record(MissionAuditEventType.MISSION_ROUTE_REMOVED, mission, AuditDetails.of(ROUTE, routeId));
  }

  @NotNull
  private MissionRoute lock(@NotNull UUID missionId, @NotNull UUID routeId) {
    return Entities.require(routes.lock(routeId, missionId), NOT_FOUND);
  }

  @NotNull
  private Adopted adoptedFromJob(
      @NotNull JobOwner owner,
      @NotNull UUID missionId,
      @NotNull MissionRoute route,
      @NotNull MissionRouteContentRequest request) {
    JobRoute found = plannedBy(request.source(), owner);
    FleetBoard board = fleets.read(missionId);
    List<UUID> units =
        request.fleet() == null ? flyingUnits(route.getFleet(), board) : request.fleet();
    return new Adopted(found.kind(), planOf(found, units), membersOf(units, found, board));
  }

  @NotNull
  private Adopted adoptedFromFlight(
      @NotNull JobOwner owner,
      @NotNull MissionRoute route,
      @NotNull MissionRouteContentRequest request,
      @NotNull RouteContent flown) {
    List<FlownUnit> fleet = fleetInFlight(owner, route, request);
    List<FleetMember> present = route.getFleet();
    List<RouteShipEntry> entries = flown.getRequest().ships();
    return new Adopted(
        null,
        flown,
        IntStream.range(0, present.size())
            .mapToObj(position ->
                present.get(position).flying(fleet.get(position), entries.get(position)))
            .toList());
  }

  /** The flight keeps the fleet it started with, so the route has to fly with the same units. */
  @NotNull
  private List<FlownUnit> fleetInFlight(
      @NotNull JobOwner owner,
      @NotNull MissionRoute route,
      @NotNull MissionRouteContentRequest request) {
    List<FlownUnit> fleet =
        flights.lockFleet(Objects.requireNonNull(route.getId()), request.source(), owner);
    List<UUID> units = route.getFleet().stream().map(FleetMember::unitId).toList();
    if (!units.equals(fleet.stream().map(FlownUnit::unitId).toList())
        || (request.fleet() != null && !request.fleet().equals(units))) {
      throw fleetChanged();
    }
    return fleet;
  }

  /** A route that lacks stop times of its own gets those of the member who stores it. */
  private void store(
      @NotNull MissionRoute route,
      @NotNull RouteContent plan,
      @NotNull List<FleetMember> fleet,
      @NotNull UUID memberId) {
    RouteStopTimes asked = plan.getRequest().stopTimes();
    route.store(
        plan.withStopTimes(
            asked == null ? overheads.effective(memberId) : overheads.withDefaults(asked)),
        fleet,
        clock.instant().truncatedTo(ChronoUnit.MICROS));
  }

  @NotNull
  private Source sourceOf(
      @NotNull JobOwner owner,
      @NotNull UUID missionId,
      @NotNull MissionRouteCreateRequest request) {
    if (request.source() != null) {
      JobRoute found = plannedBy(request.source(), owner);
      List<UUID> units = request.fleet() == null ? List.of() : request.fleet();
      return new Source(
          SourceKind.COMPUTED,
          planOf(found, units),
          units.isEmpty() ? List.of() : membersOf(units, found, fleets.read(missionId)));
    }
    if (request.savedRouteId() != null) {
      return new Source(
          SourceKind.SAVED,
          saved.read(owner.memberId(), request.savedRouteId()).content().withoutFleet(),
          List.of());
    }
    if (request.unitRouteId() != null) {
      return new Source(
          SourceKind.UNIT,
          unitRoutes.contentOf(owner.memberId(), request.unitRouteId()),
          List.of());
    }
    return new Source(
        SourceKind.SHARED,
        shared.contentOf(owner.memberId(), Objects.requireNonNull(request.shareCode())),
        List.of());
  }

  @NotNull
  private JobRoute plannedBy(@NotNull RouteBase source, @NotNull JobOwner owner) {
    JobRoute found = computed.read(source, owner);
    if (!found.computable()) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_BASE_NOT_USABLE, "error.traderoute.edit.base");
    }
    return found;
  }

  /** Keeps the starting capital only of ships that fly for units of the mission. */
  @NotNull
  private static RouteContent planOf(@NotNull JobRoute found, @NotNull List<UUID> units) {
    RouteContent plan =
        new RouteContent(found.request(), found.ships(), found.route(), found.dataVersion());
    return units.isEmpty() ? plan.withoutFleet() : plan.withoutHangarShips();
  }

  /** Accepts only the ships the units have now, so no plan is stored for a fleet of another day. */
  @NotNull
  private static List<FleetMember> membersOf(
      @NotNull List<UUID> units, @NotNull JobRoute found, @NotNull FleetBoard board) {
    if (units.isEmpty()) {
      return List.of();
    }
    List<RouteShipEntry> entries = found.request().ships();
    if (entries.size() != units.size()) {
      throw fleetChanged();
    }
    return IntStream.range(0, entries.size())
        .mapToObj(position ->
            board
                .find(units.get(position))
                .filter(ship -> ship.obstacle() == null && ship.isIn(entries.get(position)))
                .orElseThrow(MissionRouteService::fleetChanged)
                .member(entries.get(position)))
        .toList();
  }

  @NotNull
  private static TradeRouteProblemException fleetChanged() {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_FLEET_CHANGED, "error.traderoute.fleet.changed");
  }

  private static boolean isSameFleet(
      @NotNull List<FleetMember> before, @NotNull List<FleetMember> now) {
    return described(before).equals(described(now));
  }

  /** Lists unit, starting capital, reserve and drive of each member, without a name. */
  @NotNull
  private static String described(@NotNull List<FleetMember> fleet) {
    return fleet.stream()
        .map(member ->
            "%s:%s:%d:%s"
                .formatted(
                    member.unitId(),
                    member.startingCapital() == null ? "-" : member.startingCapital(),
                    member.reservedScu(),
                    member.quantumDriveId() == null ? "-" : member.quantumDriveId()))
        .collect(Collectors.joining(","));
  }

  private void record(
      @NotNull MissionAuditEventType event,
      @NotNull RouteMission mission,
      @NotNull AuditDetails details) {
    auditRecorder.record(event, mission.id(), mission.name(), null, details);
    liveSync.missionRoutesChanged(mission.id(), mission.operationId());
  }

  /** Where a mission route came from. */
  private enum SourceKind {
    COMPUTED,
    SAVED,
    UNIT,
    SHARED
  }

  /**
   * What a new mission route is made of.
   *
   * @param kind where it came from
   * @param plan the request and the route
   * @param fleet the units it was computed for, or none
   */
  private record Source(
      @NotNull SourceKind kind, @NotNull RouteContent plan, @NotNull List<FleetMember> fleet) {}

  /**
   * What replaces a stored plan.
   *
   * @param kind the kind of the job it comes from, or {@code null} for the route's flight
   * @param plan the plan
   * @param fleet the fleet it counts with
   */
  private record Adopted(
      @Nullable RouteJobKind kind, @NotNull RouteContent plan, @NotNull List<FleetMember> fleet) {}

  /** Why a stored plan changed while its fleet stayed (REQ-TRADE-172). */
  private enum PlanCause {
    RECOMPUTATION,
    STOP_OVERHEADS,
    FLEET_SEARCH,
    WRITE_BACK;

    @NotNull
    private static PlanCause of(
        @Nullable RouteJobKind kind, @NotNull RouteContent before, @NotNull RouteContent now) {
      if (kind == null) {
        return WRITE_BACK;
      }
      if (!Objects.equals(before.getRequest().stopTimes(), now.getRequest().stopTimes())) {
        return STOP_OVERHEADS;
      }
      if (kind.isSearch()) {
        return FLEET_SEARCH;
      }
      return stopsOf(before).equals(stopsOf(now)) ? RECOMPUTATION : WRITE_BACK;
    }

    @NotNull
    private static List<@Nullable UUID> stopsOf(@NotNull RouteContent content) {
      return content.getRoute().stops().stream().map(TradeRouteStop::terminalId).toList();
    }
  }
}
