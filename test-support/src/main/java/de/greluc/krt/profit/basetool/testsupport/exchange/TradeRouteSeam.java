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

package de.greluc.krt.profit.basetool.testsupport.exchange;

import de.greluc.krt.profit.basetool.testsupport.exchange.ExchangeSeam.RelayOperation;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** The trade-route family's share of the exchange relay seam (REQ-TXCH-019, REQ-TXCH-021). */
final class TradeRouteSeam {

  /** The relay operations of the family. */
  static final @Unmodifiable List<RelayOperation> OPERATIONS =
      List.of(
          new RelayOperation(
              "GET",
              "/trade-routes/catalog",
              "/trade-routes/catalog",
              "exchange.traderoutes.plan",
              false,
              null,
              "trade-route-catalog.schema.json"),
          new RelayOperation(
              "GET",
              "/trade-routes/settings",
              "/trade-routes/settings",
              "exchange.traderoutes.plan",
              false,
              null,
              "trade-route-settings.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/search",
              "/trade-routes/jobs/search",
              "exchange.traderoutes.plan",
              false,
              "trade-route-request.schema.json",
              "trade-route-job.schema.json"),
          new RelayOperation(
              "GET",
              "/trade-routes/jobs/{id}",
              "/trade-routes/jobs/{id}",
              "exchange.traderoutes.plan",
              false,
              null,
              "trade-route-job.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/{id}/stop",
              "/trade-routes/jobs/{id}/stop",
              "exchange.traderoutes.plan",
              false,
              null,
              "trade-route-job.schema.json"),
          new RelayOperation(
              "GET",
              "/trade-routes/saved-routes",
              "/trade-routes/saved-routes",
              "exchange.traderoutes.read",
              false,
              null,
              "saved-trade-route-list.schema.json"),
          new RelayOperation(
              "GET",
              "/trade-routes/saved-routes/{id}",
              "/trade-routes/saved-routes/{id}",
              "exchange.traderoutes.read",
              false,
              null,
              "saved-trade-route.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/saved-routes",
              "/trade-routes/saved-routes",
              "exchange.traderoutes.write",
              false,
              "saved-trade-route-write.schema.json#/$defs/create",
              "saved-trade-route-write.schema.json#/$defs/written"),
          new RelayOperation(
              "POST",
              "/trade-routes/saved-routes/{id}/label",
              "/trade-routes/saved-routes/{id}/label",
              "exchange.traderoutes.write",
              false,
              "saved-trade-route-write.schema.json#/$defs/label",
              "saved-trade-route-write.schema.json#/$defs/written"),
          new RelayOperation(
              "POST",
              "/trade-routes/saved-routes/{id}/content",
              "/trade-routes/saved-routes/{id}/content",
              "exchange.traderoutes.write",
              false,
              "saved-trade-route-write.schema.json#/$defs/content",
              "saved-trade-route-write.schema.json#/$defs/written"),
          new RelayOperation(
              "POST",
              "/trade-routes/saved-routes/{id}/delete",
              "/trade-routes/saved-routes/{id}/delete",
              "exchange.traderoutes.write",
              false,
              "saved-trade-route-write.schema.json#/$defs/delete",
              "saved-trade-route-write.schema.json#/$defs/deleted"),
          new RelayOperation(
              "GET",
              "/trade-routes/flight",
              "/trade-routes/flight",
              "exchange.traderoutes.fly",
              false,
              null,
              "trade-route-flight.schema.json"),
          new RelayOperation(
              "GET",
              "/trade-routes/flight/history",
              "/trade-routes/flight/history",
              "exchange.traderoutes.fly",
              false,
              null,
              "trade-route-flight-history.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/flight",
              "/trade-routes/flight",
              "exchange.traderoutes.fly",
              false,
              "trade-route-flight-write.schema.json#/$defs/start",
              "trade-route-flight.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/flight/position",
              "/trade-routes/flight/position",
              "exchange.traderoutes.fly",
              false,
              "trade-route-flight-write.schema.json#/$defs/position",
              "trade-route-flight.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/flight/loading-jobs/{id}",
              "/trade-routes/flight/loading-jobs/{id}",
              "exchange.traderoutes.fly",
              false,
              "trade-route-flight-write.schema.json#/$defs/tick",
              "trade-route-flight.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/flight/marks",
              "/trade-routes/flight/marks",
              "exchange.traderoutes.fly",
              false,
              "trade-route-flight-write.schema.json#/$defs/marks",
              "trade-route-flight.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/flight/undo",
              "/trade-routes/flight/undo",
              "exchange.traderoutes.fly",
              false,
              "trade-route-flight-write.schema.json#/$defs/counter",
              "trade-route-flight.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/flight/redo",
              "/trade-routes/flight/redo",
              "exchange.traderoutes.fly",
              false,
              "trade-route-flight-write.schema.json#/$defs/counter",
              "trade-route-flight.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/flight/finish",
              "/trade-routes/flight/finish",
              "exchange.traderoutes.fly",
              false,
              "trade-route-flight-write.schema.json#/$defs/counter",
              "trade-route-flight-write.schema.json#/$defs/entry"),
          new RelayOperation(
              "POST",
              "/trade-routes/flight/abandon",
              "/trade-routes/flight/abandon",
              "exchange.traderoutes.fly",
              false,
              "trade-route-flight-write.schema.json#/$defs/counter",
              "trade-route-flight-write.schema.json#/$defs/entry"),
          new RelayOperation(
              "POST",
              "/trade-routes/flight/history/{id}/delete",
              "/trade-routes/flight/history/{id}/delete",
              "exchange.traderoutes.fly",
              false,
              "trade-route-flight-write.schema.json#/$defs/delete",
              "trade-route-flight-write.schema.json#/$defs/entry"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/open-saved",
              "/trade-routes/jobs/open-saved",
              "exchange.traderoutes.plan",
              false,
              "trade-route-open.schema.json#/$defs/saved",
              "trade-route-job.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/open-shared",
              "/trade-routes/jobs/open-shared",
              "exchange.traderoutes.plan",
              false,
              "trade-route-open.schema.json#/$defs/shared",
              "trade-route-job.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/replan",
              "/trade-routes/jobs/replan",
              "exchange.traderoutes.plan",
              false,
              "trade-route-step.schema.json#/$defs/replan",
              "trade-route-job.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/optimise",
              "/trade-routes/jobs/optimise",
              "exchange.traderoutes.plan",
              false,
              "trade-route-step.schema.json#/$defs/optimise",
              "trade-route-job.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/candidates",
              "/trade-routes/jobs/candidates",
              "exchange.traderoutes.plan",
              false,
              "trade-route-step.schema.json#/$defs/candidates",
              "trade-route-job.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/alternatives",
              "/trade-routes/jobs/alternatives",
              "exchange.traderoutes.plan",
              false,
              "trade-route-step.schema.json#/$defs/alternatives",
              "trade-route-job.schema.json"),
          new RelayOperation(
              "GET",
              "/trade-routes/stop-ratings",
              "/trade-routes/stop-ratings",
              "exchange.stopratings.read",
              false,
              null,
              "stop-ratings.schema.json"),
          new RelayOperation(
              "GET",
              "/trade-routes/stop-ratings/mine",
              "/trade-routes/stop-ratings/mine",
              "exchange.stopratings.read",
              false,
              null,
              "stop-rating-reports.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/stop-ratings/reports",
              "/trade-routes/stop-ratings/reports",
              "exchange.stopratings.write",
              false,
              "stop-rating-write.schema.json#/$defs/report",
              "stop-rating-write.schema.json#/$defs/reported"),
          new RelayOperation(
              "POST",
              "/trade-routes/stop-ratings/reports/{id}/delete",
              "/trade-routes/stop-ratings/reports/{id}/delete",
              "exchange.stopratings.write",
              false,
              "stop-rating-write.schema.json#/$defs/delete",
              "stop-rating-write.schema.json#/$defs/deleted"));

  /** The refusals of the family a client gets as the backend answers them. */
  private static final @Unmodifiable Set<String> REFUSALS =
      Set.of(
          "TRADE_ROUTE_DAILY_CAP",
          "TRADE_ROUTE_BUDGET_EXCEEDED",
          "TRADE_ROUTE_SEARCH_BUSY",
          "TRADE_ROUTE_LONG_SLOT_FULL",
          "TRADE_ROUTE_FAST_LANE_BUSY",
          "TRADE_ROUTE_EDIT_LIMIT_REACHED",
          "TRADE_ROUTE_SAVED_LIMIT_REACHED",
          "TRADE_ROUTE_JOB_EXPIRED",
          "TRADE_ROUTE_BASE_NOT_USABLE",
          "TRADE_ROUTE_UNKNOWN_REFERENCE",
          "TRADE_ROUTE_STOPS_INVALID",
          "TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT",
          "TRADE_ROUTE_SYSTEM_UNREACHABLE",
          "TRADE_ROUTE_POSITION_INVALID",
          "TRADE_ROUTE_MARK_INVALID",
          "TRADE_ROUTE_PATH_NOT_FITTING",
          "TRADE_ROUTE_BUILD_START_INVALID",
          "TRADE_ROUTE_HOLD_NOT_ALLOWED",
          "TRADE_ROUTE_NOT_FOUND",
          "TRADE_ROUTE_SHARE_NOT_FOUND",
          "TRADE_ROUTE_NO_FLIGHT",
          "TRADE_ROUTE_FLIGHT_RUNNING",
          "TRADE_ROUTE_TICK_OUT_OF_BOUNDS");

  private TradeRouteSeam() {}

  /**
   * Adds the family's refusals to the codes of the other families.
   *
   * @param codes the codes of the other families
   * @return all of them
   */
  static @NotNull @Unmodifiable Set<String> withRefusals(@NotNull String... codes) {
    return Stream.concat(REFUSALS.stream(), Arrays.stream(codes))
        .collect(Collectors.toUnmodifiableSet());
  }
}
