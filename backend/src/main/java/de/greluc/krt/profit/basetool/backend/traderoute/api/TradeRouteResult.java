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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import java.time.Instant;
import java.util.List;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a route job found. It holds no member data, so members with equal requests share it
 * (REQ-TRADE-040).
 *
 * @param dataVersion the data it was computed on
 * @param dataAt when the prices of that data were last synced, or {@code null} when nobody knows
 *     and for a route shown as it was stored
 * @param routes the routes, the best first; one for an edit, none for a list
 * @param candidates the terminals for a further stop, or {@code null} for any other job
 * @param alternatives what else a stop can load, or {@code null} for any other job
 * @param refusal why the edit could not be made or the opened route not be computed, or {@code
 *     null} when it was
 * @param unknownReference the id of the stored request that names nothing any more, or {@code null}
 *     for any other refusal
 * @param deviations what became of the stored route that was opened, or {@code null} for any other
 *     job (REQ-TRADE-085)
 */
public record TradeRouteResult(
    @NotNull String dataVersion,
    @Nullable Instant dataAt,
    @With @NotNull @Unmodifiable List<TradeRoute> routes,
    @With @Nullable TradeRouteCandidates candidates,
    @Nullable @Unmodifiable List<TradeRouteAlternative> alternatives,
    @Nullable TradeRouteProblemCode refusal,
    @Nullable UnknownRouteReference unknownReference,
    @With @Nullable TradeRouteDeviations deviations) {

  /** Copies the lists. */
  public TradeRouteResult {
    routes = List.copyOf(routes);
    alternatives = alternatives == null ? null : List.copyOf(alternatives);
  }

  /**
   * Marks no route as an estimate for a reason the reader does not see (REQ-TRADE-104).
   *
   * @param told the ships as the reader sees them
   * @return the result
   */
  @NotNull
  TradeRouteResult toldWith(@NotNull List<RouteJobShip> told) {
    return withRoutes(routes.stream().map(route -> route.toldWith(told)).toList());
  }

  /**
   * Holds routes.
   *
   * @param dataVersion the data they were computed on
   * @param dataAt when the prices of that data were last synced, or {@code null} when nobody knows
   * @param routes the routes, the best first
   * @return the result
   */
  @NotNull
  public static TradeRouteResult ofRoutes(
      @NotNull String dataVersion, @Nullable Instant dataAt, @NotNull List<TradeRoute> routes) {
    return new TradeRouteResult(dataVersion, dataAt, routes, null, null, null, null, null);
  }

  /**
   * Says why an edit could not be made.
   *
   * @param dataVersion the data it was tried on
   * @param dataAt when the prices of that data were last synced, or {@code null} when nobody knows
   * @param refusal the reason
   * @return the result
   */
  @NotNull
  public static TradeRouteResult refused(
      @NotNull String dataVersion,
      @Nullable Instant dataAt,
      @NotNull TradeRouteProblemCode refusal) {
    return new TradeRouteResult(dataVersion, dataAt, List.of(), null, null, refusal, null, null);
  }

  /**
   * Shows a stored route as it was, since it can no longer be computed.
   *
   * @param dataVersion the data it was stored with
   * @param stored the stored route
   * @param refusal the reason
   * @param unknownReference the id that names nothing any more, or {@code null} for another reason
   * @param deviations what became of the route
   * @return the result
   */
  @NotNull
  public static TradeRouteResult notComputable(
      @NotNull String dataVersion,
      @NotNull TradeRoute stored,
      @NotNull TradeRouteProblemCode refusal,
      @Nullable UnknownRouteReference unknownReference,
      @NotNull TradeRouteDeviations deviations) {
    return new TradeRouteResult(
        dataVersion, null, List.of(stored), null, null, refusal, unknownReference, deviations);
  }
}
