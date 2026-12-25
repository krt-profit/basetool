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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.OtherShips;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.ReopenedRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteReopening;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.StoredRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;

/** Opens a member's saved routes (REQ-TRADE-084 to REQ-TRADE-086). */
@Slf4j
@Service
@RequiredArgsConstructor
public class SavedRouteOpening {

  private final SavedRouteService routes;
  private final RouteReopening reopening;
  private final OtherShips otherShips;

  /**
   * Computes a saved route anew on its stops; the result shows what became of it. The snapshot is
   * replaced once the computation ran to its end.
   *
   * @param owner the member and the channel the job is started through
   * @param routeId the saved route
   * @return the saved route and the job
   * @throws TradeRouteProblemException when the member's budget is used up or the fast lane has no
   *     room; the route then does not count as opened
   */
  @NotNull
  public SavedRouteOpened open(@NotNull JobOwner owner, @NotNull UUID routeId) {
    return open(owner, routeId, _ -> {});
  }

  /**
   * Computes a saved route anew on its stops for a caller that may refuse the job.
   *
   * @param owner the member and the channel the job is started through
   * @param routeId the saved route
   * @param admission looks at the job; when it throws, the route does not count as opened and keeps
   *     its snapshot
   * @return the saved route and the job
   * @throws TradeRouteProblemException when the member's budget is used up or the fast lane has no
   *     room; the route then does not count as opened
   */
  @NotNull
  public SavedRouteOpened open(
      @NotNull JobOwner owner, @NotNull UUID routeId, @NotNull Consumer<RouteJob> admission) {
    UUID memberId = owner.memberId();
    StoredRoute stored = routes.read(memberId, routeId);
    CompletableFuture<Void> admitted = new CompletableFuture<>();
    ReopenedRoute reopened =
        reopening.reopen(
            stored,
            owner,
            today -> {
              CompletableFuture<Void> _ = admitted.thenRun(() -> refresh(memberId, stored, today));
            });
    admission.accept(reopened.job());
    admitted.complete(null);
    return new SavedRouteOpened(
        routes.markOpened(memberId, stored, reopened.state()), reopened.job());
  }

  /**
   * Computes a saved route on its stops with other ships. The route keeps its request and its
   * snapshot and only counts as opened.
   *
   * @param owner the member and the channel the job is started through
   * @param routeId the saved route
   * @param ships the ships to count with
   * @param admission looks at the job; when it throws, the route does not count as opened
   * @return the saved route and the job
   * @throws TradeRouteProblemException when a ship names nothing the member may use, the member's
   *     budget is used up or the fast lane has no room
   */
  @NotNull
  public SavedRouteOpened openWith(
      @NotNull JobOwner owner,
      @NotNull UUID routeId,
      @NotNull List<RouteShipEntry> ships,
      @NotNull Consumer<RouteJob> admission) {
    UUID memberId = owner.memberId();
    StoredRoute stored = routes.read(memberId, routeId);
    StoredRoute flown =
        new StoredRoute(
            stored.id(), stored.contentVersion(), otherShips.on(stored.content(), ships, memberId));
    ReopenedRoute reopened = reopening.reopen(flown, owner, _ -> {});
    admission.accept(reopened.job());
    return new SavedRouteOpened(routes.markOpened(memberId, stored, null), reopened.job());
  }

  /** Keeps the computed route readable when only its snapshot could not be stored. */
  private void refresh(
      @NotNull UUID memberId, @NotNull StoredRoute stored, @NotNull RouteContent today) {
    try {
      routes.refresh(memberId, stored, today);
    } catch (RuntimeException e) {
      log.warn("The snapshot of saved route {} was not refreshed", stored.id(), e);
    }
  }
}
