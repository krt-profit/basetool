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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.unit;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.TradeRouteAuditEventType;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitLabels;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitReferenceDto;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.scope.api.ScopePredicate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.MemberRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.SourceRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.StoredRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteContentRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteLabelRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteAccess.Rights;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteRepository.UnitCount;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Keeps the route lists of the org units (REQ-TRADE-093 to REQ-TRADE-096). A route the caller may
 * not read answers like one that does not exist.
 */
@Service
@RequiredArgsConstructor
public class UnitRouteService implements MemberRoutes {

  /** How many routes an org unit keeps. */
  public static final int MAX_PER_UNIT = 100;

  private static final String NOT_FOUND = "Unit route not found";

  private final UnitRouteRepository routes;
  private final UnitRouteAccess access;
  private final OrgUnitRepository orgUnits;
  private final SavedRouteService saved;
  private final SourceRoutes sources;
  private final AuditRecorder auditRecorder;
  private final TradeRouteLiveSync liveSync;
  private final TransactionTemplate transaction;
  private final Clock clock;

  @Override
  public @NotNull String summaryKey() {
    return "unitRoutesUncredited";
  }

  @Override
  @Transactional(readOnly = true)
  public long countOf(@NotNull UUID memberId) {
    return routes.countByContributorId(memberId);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockOf(@NotNull Collection<UUID> memberIds) {
    routes.lockAllOf(memberIds);
  }

  /**
   * Lists the unit routes the caller reads.
   *
   * @param memberId the caller
   * @param unitId the unit to narrow to, or {@code null} for every unit in the active context
   * @return the routes by unit and name
   * @throws AccessDeniedException when the caller does not read the named unit's routes
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<UnitRouteSummary> list(@NotNull UUID memberId, @Nullable UUID unitId) {
    ScopePredicate scope = access.readable();
    if (unitId != null && !scope.permits(unitId)) {
      throw new AccessDeniedException("The routes of this unit are not visible");
    }
    Rights rights = access.rightsOf(memberId);
    return routes
        .findLines(scope.adminAllScope(), scope.activeOrgUnitId(), scope.memberOrgUnitIds(), unitId)
        .stream()
        .map(line -> summary(line, rights))
        .toList();
  }

  /**
   * Tells how wide the caller reads.
   *
   * @return whether the caller reads the routes of every unit that is active or keeps a route
   */
  @NotNull
  @Transactional(readOnly = true)
  public UnitRouteReach reach() {
    ScopePredicate scope = access.readable();
    return new UnitRouteReach(
        scope.adminAllScope()
            || (scope.memberOrgUnitIds().containsAll(orgUnits.findAllActiveOrgUnitIds())
                && scope.memberOrgUnitIds().containsAll(routes.findOwningOrgUnitIds())));
  }

  /**
   * Lists the units the caller may add a route to.
   *
   * @param memberId the caller
   * @return the active units by name
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<UnitRouteTarget> targets(@NotNull UUID memberId) {
    Rights rights = access.rightsOf(memberId);
    List<OrgUnit> units =
        orgUnits.findAllActiveWithParent().stream()
            .filter(unit -> rights.mayAdd(unit.getId()))
            .sorted(Comparator.comparing(OrgUnit::getName).thenComparing(OrgUnit::getId))
            .toList();
    Map<UUID, Long> counts =
        routes.countPerUnit(units.stream().map(OrgUnit::getId).toList()).stream()
            .collect(Collectors.toMap(UnitCount::getUnitId, UnitCount::getRoutes));
    return units.stream()
        .map(unit ->
            new UnitRouteTarget(
                new OrgUnitReferenceDto(
                    unit.getId(), unit.getName(), unit.getShorthand(), unit.getKind()),
                counts.getOrDefault(unit.getId(), 0L),
                MAX_PER_UNIT))
        .toList();
  }

  /**
   * Adds a copy of a route to a unit's list; it holds ship types and no starting capital.
   *
   * @param owner the member and the channel a computed route was found through
   * @param request the unit, the route and its label
   * @return the unit route
   * @throws AccessDeniedException when the caller may not add to the unit
   * @throws TradeRouteProblemException when the member has no such route, or the unit keeps too
   *     many already
   */
  @NotNull
  public UnitRouteSummary add(@NotNull JobOwner owner, @NotNull UnitRouteCreateRequest request) {
    transaction.executeWithoutResult(_ -> unitWithRoom(owner, request.owningOrgUnitId()));
    RouteBase source = request.source();
    RouteContent content =
        source == null
            ? saved.read(owner.memberId(), Objects.requireNonNull(request.savedRouteId())).content()
            : sources.contentOf(source, owner);
    return transaction.execute(_ -> {
      UnitRoute route = new UnitRoute();
      route.setOwningOrgUnit(unitWithRoom(owner, request.owningOrgUnitId()));
      if (source != null) {
        sources.requireUnchanged(source, owner);
      }
      route.setContributorId(owner.memberId());
      route.setName(request.name());
      route.setNote(request.note());
      store(route, content);
      return written(route, owner.memberId(), TradeRouteAuditEventType.UNIT_ROUTE_CREATED, 0);
    });
  }

  /** Finds a unit the member may add a route to and locks its list. */
  @NotNull
  private OrgUnit unitWithRoom(@NotNull JobOwner owner, @NotNull UUID unitId) {
    if (!access.rightsOf(owner.memberId()).mayAdd(unitId)) {
      throw new AccessDeniedException("Only the unit's members add routes to its list");
    }
    OrgUnit unit =
        Entities.require(
            orgUnits.findById(unitId).filter(OrgUnit::isActive), "Active org unit not found");
    routes.lockLimit(unitId);
    if (routes.countByOwningOrgUnitId(unitId) >= MAX_PER_UNIT) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_UNIT_LIMIT_REACHED, "error.traderoute.unit.limit");
    }
    return unit;
  }

  /**
   * Replaces the name and the note.
   *
   * @param memberId the caller
   * @param routeId the unit route
   * @param request the label and the counter it is based on
   * @return the unit route after the change
   * @throws AccessDeniedException when the caller reads the route and may not change it
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  @NotNull
  @Transactional
  public UnitRouteSummary changeLabel(
      @NotNull UUID memberId, @NotNull UUID routeId, @NotNull SavedRouteLabelRequest request) {
    UnitRoute route = lockChangeable(memberId, routeId);
    OptimisticLock.checkRequired(
        route.getLabelVersion(), request.labelVersion(), UnitRoute.class, routeId);
    if (route.getName().equals(request.name()) && Objects.equals(route.getNote(), request.note())) {
      return summary(line(routeId), access.rightsOf(memberId));
    }
    route.setName(request.name());
    route.setNote(request.note());
    route.setLabelVersion(route.getLabelVersion() + 1);
    return written(
        route,
        memberId,
        TradeRouteAuditEventType.UNIT_ROUTE_LABEL_CHANGED,
        route.getLabelVersion());
  }

  /**
   * Replaces the request, the stops and the snapshot by those of a route one of the caller's jobs
   * found (REQ-TRADE-106), or of the route the caller flies (REQ-TRADE-148).
   *
   * @param owner the member and the channel the job was started through
   * @param routeId the unit route
   * @param request the job's route or the flight, and the counter the change is based on
   * @return the unit route after the change
   * @throws AccessDeniedException when the caller reads the route and may not change it
   * @throws TradeRouteProblemException when the member has no such route
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  @NotNull
  public UnitRouteSummary replaceContent(
      @NotNull JobOwner owner, @NotNull UUID routeId, @NotNull SavedRouteContentRequest request) {
    transaction.executeWithoutResult(_ -> lockCurrent(owner, routeId, request));
    RouteContent content = sources.contentOf(request.source(), owner);
    return transaction.execute(_ -> {
      UnitRoute route = lockCurrent(owner, routeId, request);
      sources.requireUnchanged(request.source(), owner);
      store(route, content);
      route.setContentVersion(route.getContentVersion() + 1);
      return written(
          route,
          owner.memberId(),
          TradeRouteAuditEventType.UNIT_ROUTE_CONTENT_REPLACED,
          route.getContentVersion());
    });
  }

  @NotNull
  private UnitRoute lockCurrent(
      @NotNull JobOwner owner, @NotNull UUID routeId, @NotNull SavedRouteContentRequest request) {
    UnitRoute route = lockChangeable(owner.memberId(), routeId);
    OptimisticLock.checkRequired(
        route.getContentVersion(), request.contentVersion(), UnitRoute.class, routeId);
    return route;
  }

  /**
   * Reads a unit route to compute it anew.
   *
   * @param memberId the caller
   * @param routeId the unit route
   * @return its line and its content; the line is never newer than the content, so an update based
   *     on the line's counter cannot overwrite a change the caller did not see
   */
  @NotNull
  @Transactional(readOnly = true)
  Read read(@NotNull UUID memberId, @NotNull UUID routeId) {
    UnitRouteLine line = line(routeId);
    UnitRoute route = Entities.require(routes.findById(routeId).filter(access::canRead), NOT_FOUND);
    return new Read(
        summary(line, access.rightsOf(memberId)),
        new StoredRoute(routeId, route.getContentVersion(), route.getContent()));
  }

  /**
   * Shows a unit route as it is stored (REQ-TRADE-193).
   *
   * @param memberId the caller
   * @param routeId the unit route
   * @return the route with its snapshot
   */
  @NotNull
  @Transactional(readOnly = true)
  public UnitRouteDetail show(@NotNull UUID memberId, @NotNull UUID routeId) {
    Read read = read(memberId, routeId);
    return new UnitRouteDetail(read.summary(), read.stored().content().toldRoute());
  }

  /**
   * Reads what a unit route is called.
   *
   * @param routeId the unit route
   * @return its name, or nothing when it is gone or the caller may not read it
   */
  @NotNull
  @Transactional(readOnly = true)
  public Optional<String> nameOf(@NotNull UUID routeId) {
    return routes
        .findLine(routeId)
        .filter(line -> access.canRead(line.unit().getId()))
        .map(UnitRouteLine::name);
  }

  /**
   * Reads what a unit route consists of, to copy it elsewhere.
   *
   * @param memberId the caller
   * @param routeId the unit route
   * @return its content
   */
  @NotNull
  @Transactional(readOnly = true)
  public RouteContent contentOf(@NotNull UUID memberId, @NotNull UUID routeId) {
    return read(memberId, routeId).stored().content();
  }

  /**
   * Deletes a unit route for good.
   *
   * @param memberId the caller
   * @param routeId the unit route
   * @param contentVersion the counter of the content the caller last saw
   * @throws AccessDeniedException when the caller reads the route and may not change it
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  @Transactional
  public void delete(@NotNull UUID memberId, @NotNull UUID routeId, long contentVersion) {
    UnitRoute route = lockChangeable(memberId, routeId);
    OptimisticLock.checkRequired(
        route.getContentVersion(), contentVersion, UnitRoute.class, routeId);
    routes.delete(route);
    announce(route, TradeRouteAuditEventType.UNIT_ROUTE_DELETED, contentVersion);
  }

  @NotNull
  private UnitRoute lockChangeable(@NotNull UUID memberId, @NotNull UUID routeId) {
    UnitRoute route = Entities.require(routes.lock(routeId).filter(access::canRead), NOT_FOUND);
    if (!access
        .rightsOf(memberId)
        .mayChange(route.getOwningOrgUnit().getId(), route.getContributorId())) {
      throw new AccessDeniedException("Only the contributor and the unit's managers change it");
    }
    return route;
  }

  private void store(@NotNull UnitRoute route, @NotNull RouteContent content) {
    route.setContent(content.withoutMemberShips());
    route.setSnapshotAt(now());
  }

  @NotNull
  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }

  @NotNull
  private UnitRouteSummary written(
      @NotNull UnitRoute route,
      @NotNull UUID memberId,
      @NotNull TradeRouteAuditEventType event,
      long version) {
    UnitRoute stored = routes.saveAndFlush(route);
    announce(stored, event, version);
    return summary(line(stored.getId()), access.rightsOf(memberId));
  }

  @NotNull
  private UnitRouteLine line(@NotNull UUID routeId) {
    return Entities.require(routes.findLine(routeId), NOT_FOUND);
  }

  @NotNull
  private static UnitRouteSummary summary(@NotNull UnitRouteLine line, @NotNull Rights rights) {
    return UnitRouteSummary.of(
        line,
        rights.isOwn(line.contributorId()),
        rights.mayChange(line.unit().getId(), line.contributorId()));
  }

  private void announce(
      @NotNull UnitRoute route, @NotNull TradeRouteAuditEventType event, long version) {
    RouteContent content = route.getContent();
    auditRecorder.record(
        event,
        route.getId(),
        content.auditLabel(),
        route.getContributorId(),
        AuditDetails.of("orgUnit", OrgUnitLabels.ref(route.getOwningOrgUnit()))
            .with("stops", content.getStopCount())
            .with("ships", content.getShipCount())
            .with("version", version));
    liveSync.unitRoutesChanged(route.getOwningOrgUnit().getId());
  }

  /**
   * A unit route as it is opened.
   *
   * @param summary its line
   * @param stored its content
   */
  record Read(@NotNull UnitRouteSummary summary, @NotNull StoredRoute stored) {}
}
