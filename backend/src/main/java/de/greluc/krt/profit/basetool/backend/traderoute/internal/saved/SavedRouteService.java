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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.saved;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.TradeRouteAuditEventType;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.MemberRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.ReopenedRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.SourceRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.StoredRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Keeps each member's own saved routes (REQ-TRADE-080 to REQ-TRADE-083). A route of another member
 * answers like one that does not exist.
 */
@Service
@RequiredArgsConstructor
public class SavedRouteService implements MemberRoutes {

  /** How many routes a member keeps. */
  public static final int MAX_PER_MEMBER = 50;

  private static final String NOT_FOUND = "Saved route not found";

  private final SavedRouteRepository routes;
  private final SourceRoutes sources;
  private final AuditRecorder auditRecorder;
  private final TradeRouteLiveSync liveSync;
  private final TransactionTemplate transaction;
  private final Clock clock;

  @Override
  public @NotNull String summaryKey() {
    return "savedRoutes";
  }

  @Override
  @Transactional(readOnly = true)
  public long countOf(@NotNull UUID memberId) {
    return routes.countByUserId(memberId);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockOf(@NotNull Collection<UUID> memberIds) {
    routes.lockAllOf(memberIds);
  }

  /**
   * Lists a member's saved routes.
   *
   * @param memberId the member
   * @return the routes, last opened first
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<SavedRouteSummary> list(@NotNull UUID memberId) {
    return List.copyOf(routes.findSummaries(memberId));
  }

  /**
   * Saves a route one of the member's jobs found, or the one the member flies.
   *
   * @param owner the member and the channel the job was started through
   * @param request the job's route or the flight, and the label
   * @return the saved route
   * @throws TradeRouteProblemException when the member has no such route, or keeps too many already
   */
  @NotNull
  public SavedRouteSummary save(@NotNull JobOwner owner, @NotNull SavedRouteCreateRequest request) {
    transaction.executeWithoutResult(_ -> requireRoom(owner.memberId()));
    RouteContent content = sources.contentOf(request.source(), owner);
    return transaction.execute(_ -> {
      requireRoom(owner.memberId());
      sources.requireUnchanged(request.source(), owner);
      return created(
          owner.memberId(), content, new SavedRouteLabel(request.name(), request.note()));
    });
  }

  /**
   * Saves a route another part of the tool holds.
   *
   * @param memberId the member
   * @param content the route
   * @param label what the member calls it
   * @return the saved route
   * @throws TradeRouteProblemException when the member keeps too many already
   */
  @NotNull
  @Transactional
  public SavedRouteSummary save(
      @NotNull UUID memberId, @NotNull RouteContent content, @NotNull SavedRouteLabel label) {
    requireRoom(memberId);
    return created(memberId, content, label);
  }

  /** Locks the member's routes, so that a flight a route is saved from is locked after them. */
  private void requireRoom(@NotNull UUID memberId) {
    routes.lockLimit(memberId);
    if (routes.countByUserId(memberId) >= MAX_PER_MEMBER) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_SAVED_LIMIT_REACHED, "error.traderoute.saved.limit");
    }
  }

  @NotNull
  private SavedRouteSummary created(
      @NotNull UUID memberId, @NotNull RouteContent content, @NotNull SavedRouteLabel label) {
    SavedRoute route = new SavedRoute();
    route.setUserId(memberId);
    route.setName(label.name());
    route.setNote(label.note());
    route.setLastOpenedAt(now());
    store(route, content);
    return written(route, TradeRouteAuditEventType.SAVED_ROUTE_CREATED, route.getContentVersion());
  }

  /**
   * Replaces the name and the note.
   *
   * @param memberId the member
   * @param routeId the saved route
   * @param request the label and the counter it is based on
   * @return the saved route after the change
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  @NotNull
  @Transactional
  public SavedRouteSummary changeLabel(
      @NotNull UUID memberId, @NotNull UUID routeId, @NotNull SavedRouteLabelRequest request) {
    SavedRoute route = lockOwn(memberId, routeId);
    OptimisticLock.checkRequired(
        route.getLabelVersion(), request.labelVersion(), SavedRoute.class, routeId);
    if (route.getName().equals(request.name()) && Objects.equals(route.getNote(), request.note())) {
      return summary(route);
    }
    route.setName(request.name());
    route.setNote(request.note());
    route.setLabelVersion(route.getLabelVersion() + 1);
    return written(
        route, TradeRouteAuditEventType.SAVED_ROUTE_LABEL_CHANGED, route.getLabelVersion());
  }

  /**
   * Replaces the request, the stops and the snapshot by those of a route one of the member's jobs
   * found, or of the route the member flies.
   *
   * @param owner the member and the channel the job was started through
   * @param routeId the saved route
   * @param request the job's route and the counter the change is based on
   * @return the saved route after the change
   * @throws TradeRouteProblemException when the member has no such computed route
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  @NotNull
  public SavedRouteSummary replaceContent(
      @NotNull JobOwner owner, @NotNull UUID routeId, @NotNull SavedRouteContentRequest request) {
    transaction.executeWithoutResult(_ -> lockCurrent(owner, routeId, request));
    RouteContent content = sources.contentOf(request.source(), owner);
    return transaction.execute(_ -> {
      SavedRoute route = lockCurrent(owner, routeId, request);
      sources.requireUnchanged(request.source(), owner);
      store(route, content);
      route.setContentVersion(route.getContentVersion() + 1);
      route.setLastOpen(ReopenedRoute.State.COMPUTABLE);
      return written(
          route, TradeRouteAuditEventType.SAVED_ROUTE_CONTENT_REPLACED, route.getContentVersion());
    });
  }

  @NotNull
  private SavedRoute lockCurrent(
      @NotNull JobOwner owner, @NotNull UUID routeId, @NotNull SavedRouteContentRequest request) {
    SavedRoute route = lockOwn(owner.memberId(), routeId);
    OptimisticLock.checkRequired(
        route.getContentVersion(), request.contentVersion(), SavedRoute.class, routeId);
    return route;
  }

  /**
   * Reads a saved route to compute it anew.
   *
   * @param memberId the member
   * @param routeId the saved route
   * @return its content
   */
  @NotNull
  @Transactional(readOnly = true)
  public StoredRoute read(@NotNull UUID memberId, @NotNull UUID routeId) {
    SavedRoute route = own(memberId, routeId);
    return new StoredRoute(routeId, route.getContentVersion(), route.getContent());
  }

  /**
   * Shows a saved route as it is stored (REQ-TRADE-193). It does not count as opened.
   *
   * @param memberId the member
   * @param routeId the saved route
   * @return the route with its snapshot
   */
  @NotNull
  @Transactional(readOnly = true)
  public SavedRouteDetail show(@NotNull UUID memberId, @NotNull UUID routeId) {
    SavedRoute route = own(memberId, routeId);
    return new SavedRouteDetail(summary(route), route.getContent().getRoute());
  }

  /**
   * Lists a member's saved routes with their contents.
   *
   * @param memberId the member
   * @return the routes, last opened first
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<SavedRouteContent> contents(@NotNull UUID memberId) {
    return routes.findByUserIdOrderByLastOpenedAtDescIdAsc(memberId).stream()
        .map(SavedRouteService::withContent)
        .toList();
  }

  /**
   * Reads a saved route with its content.
   *
   * @param memberId the member
   * @param routeId the saved route
   * @return the route
   */
  @NotNull
  @Transactional(readOnly = true)
  public SavedRouteContent content(@NotNull UUID memberId, @NotNull UUID routeId) {
    return withContent(own(memberId, routeId));
  }

  /**
   * Reads a saved route with its content and locks it until the caller's transaction ends.
   *
   * @param memberId the member
   * @param routeId the saved route
   * @return the route
   */
  @NotNull
  @Transactional(propagation = Propagation.MANDATORY)
  public SavedRouteContent lockedContent(@NotNull UUID memberId, @NotNull UUID routeId) {
    return withContent(lockOwn(memberId, routeId));
  }

  @NotNull
  private static SavedRouteContent withContent(@NotNull SavedRoute route) {
    return new SavedRouteContent(summary(route), route.getContent());
  }

  /**
   * Notes that a saved route was opened; no counter moves.
   *
   * @param memberId the member
   * @param opened the route as it was read
   * @param state how much of it still stands, or {@code null} when it was opened with other ships
   * @return the saved route with the content counter of the opened content, which may be older than
   *     the stored one
   */
  @NotNull
  @Transactional
  SavedRouteSummary markOpened(
      @NotNull UUID memberId, @NotNull StoredRoute opened, @Nullable ReopenedRoute.State state) {
    SavedRoute route = lockOwn(memberId, opened.id());
    route.setLastOpenedAt(now());
    if (state != null && route.getContentVersion() == opened.contentVersion()) {
      route.setLastOpen(state);
    }
    liveSync.savedChanged(memberId);
    return summary(routes.saveAndFlush(route)).withContentVersion(opened.contentVersion());
  }

  /**
   * Replaces the snapshot of an opened route by today's, unless its content changed meanwhile or it
   * is gone; no counter moves (REQ-TRADE-086).
   *
   * @param memberId the member
   * @param opened the route as it was read
   * @param today the same request with today's snapshot
   */
  @Transactional
  void refresh(@NotNull UUID memberId, @NotNull StoredRoute opened, @NotNull RouteContent today) {
    routes
        .lockOwn(opened.id(), memberId)
        .filter(route -> route.getContentVersion() == opened.contentVersion())
        .ifPresent(route -> {
          store(route, today);
          liveSync.savedChanged(memberId);
        });
  }

  /**
   * Deletes a saved route for good.
   *
   * @param memberId the member
   * @param routeId the saved route
   * @param contentVersion the counter of the content the caller last saw
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  @Transactional
  public void delete(@NotNull UUID memberId, @NotNull UUID routeId, long contentVersion) {
    SavedRoute route = lockOwn(memberId, routeId);
    OptimisticLock.checkRequired(
        route.getContentVersion(), contentVersion, SavedRoute.class, routeId);
    routes.delete(route);
    announce(route, TradeRouteAuditEventType.SAVED_ROUTE_DELETED, contentVersion);
  }

  private void store(@NotNull SavedRoute route, @NotNull RouteContent content) {
    route.setContent(content);
    route.setSnapshotAt(now());
  }

  @NotNull
  private SavedRoute own(@NotNull UUID memberId, @NotNull UUID routeId) {
    return Entities.require(routes.findByIdAndUserId(routeId, memberId), NOT_FOUND);
  }

  @NotNull
  private SavedRoute lockOwn(@NotNull UUID memberId, @NotNull UUID routeId) {
    return Entities.require(routes.lockOwn(routeId, memberId), NOT_FOUND);
  }

  @NotNull
  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }

  @NotNull
  private SavedRouteSummary written(
      @NotNull SavedRoute route, @NotNull TradeRouteAuditEventType event, long version) {
    SavedRoute stored = routes.saveAndFlush(route);
    announce(stored, event, version);
    return summary(stored);
  }

  private void announce(
      @NotNull SavedRoute route, @NotNull TradeRouteAuditEventType event, long version) {
    RouteContent content = route.getContent();
    auditRecorder.record(
        event,
        route.getId(),
        content.auditLabel(),
        route.getUserId(),
        AuditDetails.of("stops", content.getStopCount())
            .with("ships", content.getShipCount())
            .with("version", version));
    liveSync.savedChanged(route.getUserId());
  }

  @NotNull
  private static SavedRouteSummary summary(@NotNull SavedRoute route) {
    RouteContent content = route.getContent();
    return new SavedRouteSummary(
        route.getId(),
        route.getName(),
        route.getNote(),
        content.getTitle(),
        content.getStopCount(),
        content.getShipCount(),
        content.getProfit(),
        content.getSeconds(),
        content.getProfitPerHour(),
        content.getCautiousProfit(),
        content.getCautiousProfitPerHour(),
        route.getLabelVersion(),
        route.getContentVersion(),
        route.getCreatedAt(),
        route.getLastOpenedAt(),
        route.getLastOpen(),
        route.getSnapshotAt());
  }
}
