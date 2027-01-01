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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ComputedRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ResolvedRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteComputation;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteComputationResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteFingerprint;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteRequestResolver;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ShipGrids;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;

/** Starts searches for the best routes (REQ-TRADE-039). */
@Service
@RequiredArgsConstructor
public class RouteSearches {

  private final JobBudget budget;
  private final RouteRequestResolver resolver;
  private final RouteComputation computation;
  private final RouteDescriber describer;
  private final RouteJobs jobs;
  private final TradeRouteProperties properties;

  /**
   * Starts a search, or hands out an equal one.
   *
   * @param request the request
   * @param owner who asks
   * @return the job
   * @throws TradeRouteProblemException when the member's budget is used up, the request cannot be
   *     answered or the search lane has no room
   */
  @NotNull
  public RouteJob search(@NotNull RouteRequest request, @NotNull JobOwner owner) {
    return search(request, owner, Map.of());
  }

  /**
   * Starts a search with the grids of a mission's current fleet.
   *
   * @param request the request
   * @param owner who asks
   * @param grids the current grids by entry, counted from zero
   * @return the started job
   */
  @NotNull
  public RouteJob search(
      @NotNull RouteRequest request,
      @NotNull JobOwner owner,
      @NotNull Map<Integer, ShipGrids> grids) {
    budget.spend(owner.memberId());
    ResolvedRequest resolved =
        grids.isEmpty()
            ? resolver.resolve(request, owner.memberId())
            : resolver.resolve(request, owner.memberId(), grids);
    RouteFingerprint inputs =
        RouteFingerprint.of(
            RouteJobKind.SEARCH, resolved, properties.search().alternatives(), null);
    return jobs.start(
        new RouteTask(
            RouteJobKind.SEARCH,
            resolved.query().maxStops(),
            inputs.digest(),
            resolved.data().currentUntil(resolved.snapshot().offers().stream()),
            resolved.request(),
            resolved.ships(),
            resolved.vanished(),
            (improved, stopped) -> compute(resolved, improved, stopped)),
        owner);
  }

  @NotNull
  private RouteWork.Outcome compute(
      @NotNull ResolvedRequest request,
      @NotNull Consumer<Supplier<TradeRouteResult>> improved,
      @NotNull BooleanSupplier stopped) {
    RouteComputationResult found =
        computation.search(
            request, route -> improved.accept(() -> describe(List.of(route), request)), stopped);
    return new RouteWork.Outcome(
        describe(found.routes(), request),
        found.complete(),
        request.data().currentUntil(found.routes().stream().flatMap(ComputedRoute::offers)));
  }

  @NotNull
  private TradeRouteResult describe(
      @NotNull List<ComputedRoute> routes, @NotNull ResolvedRequest request) {
    return TradeRouteResult.ofRoutes(
        request.data().version(),
        request.data().pricesSyncedAt(),
        describer.describe(routes, request));
  }
}
