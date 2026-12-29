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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.shared;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.TradeRouteAuditEventType;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.MemberRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.StoredRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shares routes by code as frozen copies and ends the shares (REQ-TRADE-087, REQ-TRADE-092). A
 * share of another member answers like one that does not exist.
 */
@Service
@RequiredArgsConstructor
public class SharedRouteService implements MemberRoutes {

  private static final String CAUSE_SHARING_BAN = "SHARING_BAN";

  private final SharedRouteRepository routes;
  private final SavedRouteService saved;
  private final JobRoutes computed;
  private final ShareCodes codes;
  private final AuditRecorder auditRecorder;
  private final TradeRouteLiveSync liveSync;

  @Override
  public @NotNull String summaryKey() {
    return "shares";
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
   * Lists what a member shares.
   *
   * @param memberId the member
   * @return the shares, the newest first
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<SharedRouteSummary> list(@NotNull UUID memberId) {
    Map<UUID, ShareCode> byRoute = codes.codesOf(ShareKind.ROUTE, memberId);
    return routes.findLines(memberId).stream()
        .filter(line -> byRoute.containsKey(line.id()))
        .map(line -> SharedRouteSummary.of(line, Objects.requireNonNull(byRoute.get(line.id()))))
        .toList();
  }

  /**
   * Shares a copy of a route. Every call makes a new copy with a new code. The member's sharing
   * lock comes first, since the new row refers to the account (REQ-SEC-046).
   *
   * @param owner the member and the channel a computed route was found through
   * @param request the route and its name
   * @return the share
   * @throws TradeRouteProblemException when the member has no such computed route
   * @throws de.greluc.krt.profit.basetool.backend.sharing.api.SharingRefusedException when the
   *     member is banned from sharing
   */
  @NotNull
  @Transactional
  public SharedRouteSummary share(
      @NotNull JobOwner owner, @NotNull SharedRouteCreateRequest request) {
    UUID memberId = owner.memberId();
    codes.lockForShare(memberId);
    SharedRoute route = new SharedRoute();
    route.setUserId(memberId);
    route.setName(request.name());
    route.setContent(contentOf(request, owner).withoutMemberShips());
    SharedRoute stored = routes.saveAndFlush(route);
    ShareCode code = codes.share(targetOf(stored), memberId);
    announce(stored, TradeRouteAuditEventType.SHARED_ROUTE_CREATED, sizeOf(stored));
    return SharedRouteSummary.of(lineOf(stored), code);
  }

  /**
   * Reads a shared route for whoever has its code.
   *
   * @param routeId the shared route
   * @return its name and content
   * @throws NotFoundException when it is no longer shared
   */
  @NotNull
  @Transactional(readOnly = true)
  Shared read(@NotNull UUID routeId) {
    SharedRoute route = routes.findById(routeId).orElseThrow(SharedRouteService::missing);
    return new Shared(
        route.getName(), route.getCreatedAt(), new StoredRoute(routeId, 0, route.getContent()));
  }

  /**
   * Ends a share at once; its code opens nothing from then on.
   *
   * @param memberId the member
   * @param routeId the shared route
   */
  @Transactional
  public void revoke(@NotNull UUID memberId, @NotNull UUID routeId) {
    SharedRoute route = routes.lockOwn(routeId, memberId).orElseThrow(SharedRouteService::missing);
    end(route, sizeOf(route));
  }

  /**
   * Ends everything a member shares, for a sharing ban. Every code of the member ends, also one
   * whose route is gone. The routes are locked before their codes, as when one share ends.
   *
   * @param memberId the member
   * @return how many shares ended
   */
  @Transactional
  int endAll(@NotNull UUID memberId) {
    List<SharedRoute> own = routes.lockAllOwn(memberId);
    int ended = codes.endAll(ShareKind.ROUTE, memberId).size();
    routes.deleteAll(own);
    own.forEach(route ->
        announce(
            route,
            TradeRouteAuditEventType.SHARED_ROUTE_REVOKED,
            sizeOf(route).with("cause", CAUSE_SHARING_BAN)));
    return ended;
  }

  private void end(@NotNull SharedRoute route, @NotNull AuditDetails details) {
    codes.end(targetOf(route));
    routes.deleteById(Objects.requireNonNull(route.getId()));
    announce(route, TradeRouteAuditEventType.SHARED_ROUTE_REVOKED, details);
  }

  /**
   * Makes the one answer for a route that is not shared, not shared any more or not the caller's.
   */
  @NotNull
  static NotFoundException missing() {
    return new NotFoundException("Share not found");
  }

  @NotNull
  private RouteContent contentOf(
      @NotNull SharedRouteCreateRequest request, @NotNull JobOwner owner) {
    if (request.source() == null) {
      return saved.read(owner.memberId(), Objects.requireNonNull(request.savedRouteId())).content();
    }
    return computed.contentOf(request.source(), owner);
  }

  @NotNull
  private static ShareTarget targetOf(@NotNull SharedRoute route) {
    return new ShareTarget(ShareKind.ROUTE, Objects.requireNonNull(route.getId()));
  }

  @NotNull
  private static AuditDetails sizeOf(@NotNull SharedRoute route) {
    return AuditDetails.of("stops", route.getContent().getStopCount())
        .with("ships", route.getContent().getShipCount());
  }

  private void announce(
      @NotNull SharedRoute route,
      @NotNull TradeRouteAuditEventType event,
      @NotNull AuditDetails details) {
    auditRecorder.record(
        event, route.getId(), route.getContent().auditLabel(), route.getUserId(), details);
    liveSync.sharesChanged(route.getUserId());
  }

  @NotNull
  private static SharedRouteLine lineOf(@NotNull SharedRoute route) {
    RouteContent content = route.getContent();
    return new SharedRouteLine(
        Objects.requireNonNull(route.getId()),
        route.getName(),
        content.getTitle(),
        content.getStopCount(),
        content.getShipCount(),
        content.getProfit(),
        content.getSeconds(),
        content.getProfitPerHour(),
        content.getCautiousProfit(),
        content.getCautiousProfitPerHour(),
        route.getCreatedAt());
  }

  /**
   * A shared route as a recipient gets it.
   *
   * @param name its name
   * @param sharedAt when it was shared
   * @param stored its content
   */
  record Shared(@NotNull String name, @NotNull Instant sharedAt, @NotNull StoredRoute stored) {}
}
