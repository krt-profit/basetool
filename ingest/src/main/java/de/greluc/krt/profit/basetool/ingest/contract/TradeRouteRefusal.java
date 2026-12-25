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

package de.greluc.krt.profit.basetool.ingest.contract;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * The refusals of the trade-route family beside its switch, each with the only status it is
 * answered with (REQ-TXCH-021). The constant's name is the code.
 */
@Getter
@RequiredArgsConstructor
public enum TradeRouteRefusal {
  /** {@code TRADE_ROUTE_DAILY_CAP} (REQ-TXCH-021). */
  TRADE_ROUTE_DAILY_CAP(
      HttpStatus.TOO_MANY_REQUESTS,
      "The member started the most route jobs through this client allowed for this "
          + "UTC day; start again after Retry-After."),
  /** {@code TRADE_ROUTE_BUDGET_EXCEEDED} (REQ-TXCH-021). */
  TRADE_ROUTE_BUDGET_EXCEEDED(
      HttpStatus.TOO_MANY_REQUESTS,
      "The member started too many route jobs in a minute, web and clients together; "
          + "retry after Retry-After."),
  /** {@code TRADE_ROUTE_SEARCH_BUSY} (REQ-TXCH-021). */
  TRADE_ROUTE_SEARCH_BUSY(
      HttpStatus.SERVICE_UNAVAILABLE,
      "The search slot of the connected applications is taken; retry after " + "Retry-After."),
  /** {@code TRADE_ROUTE_LONG_SLOT_FULL} (REQ-TXCH-021). */
  TRADE_ROUTE_LONG_SLOT_FULL(
      HttpStatus.SERVICE_UNAVAILABLE,
      "Too many large searches wait already; retry after Retry-After."),
  /** {@code TRADE_ROUTE_FAST_LANE_BUSY} (REQ-TXCH-021). */
  TRADE_ROUTE_FAST_LANE_BUSY(
      HttpStatus.SERVICE_UNAVAILABLE, "Too many edit steps wait already; retry after Retry-After."),
  /** {@code TRADE_ROUTE_EDIT_LIMIT_REACHED} (REQ-TXCH-021). */
  TRADE_ROUTE_EDIT_LIMIT_REACHED(
      HttpStatus.TOO_MANY_REQUESTS,
      "Two edit steps of the member wait or run already; retry after Retry-After."),
  /** {@code TRADE_ROUTE_SAVED_LIMIT_REACHED} (REQ-TXCH-021). */
  TRADE_ROUTE_SAVED_LIMIT_REACHED(
      HttpStatus.CONFLICT,
      "The member keeps the most saved routes already; delete one first; nothing was " + "saved."),
  /** {@code TRADE_ROUTE_JOB_EXPIRED} (REQ-TXCH-021). */
  TRADE_ROUTE_JOB_EXPIRED(
      HttpStatus.NOT_FOUND, "No such route job, or it expired; start it again."),
  /** {@code TRADE_ROUTE_BASE_NOT_USABLE} (REQ-TXCH-021). */
  TRADE_ROUTE_BASE_NOT_USABLE(
      HttpStatus.CONFLICT, "The named job result is no route a step or a save can use."),
  /** {@code TRADE_ROUTE_UNKNOWN_REFERENCE} (REQ-TXCH-021). */
  TRADE_ROUTE_UNKNOWN_REFERENCE(
      HttpStatus.BAD_REQUEST,
      "The reference the pointer names matches no known row; read the catalogue " + "again."),
  /** {@code TRADE_ROUTE_STOPS_INVALID} (REQ-TXCH-021). */
  TRADE_ROUTE_STOPS_INVALID(
      HttpStatus.BAD_REQUEST,
      "The stop sequence is too short or too long, names a terminal twice or repeats "
          + "a round trip's return."),
  /** {@code TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT} (REQ-TXCH-021). */
  TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT(
      HttpStatus.BAD_REQUEST, "The number of stops lies above the search limit."),
  /** {@code TRADE_ROUTE_SYSTEM_UNREACHABLE} (REQ-TXCH-021). */
  TRADE_ROUTE_SYSTEM_UNREACHABLE(
      HttpStatus.BAD_REQUEST,
      "The start, end and forced terminals cannot all reach each other; starSystems "
          + "names the systems out of reach."),
  /** {@code TRADE_ROUTE_POSITION_INVALID} (REQ-TXCH-021). */
  TRADE_ROUTE_POSITION_INVALID(HttpStatus.BAD_REQUEST, "The position lies outside the route."),
  /** {@code TRADE_ROUTE_MARK_INVALID} (REQ-TXCH-021). */
  TRADE_ROUTE_MARK_INVALID(
      HttpStatus.BAD_REQUEST, "A mark names a terminal that is not on the route."),
  /** {@code TRADE_ROUTE_PATH_NOT_FITTING} (REQ-TXCH-021). */
  TRADE_ROUTE_PATH_NOT_FITTING(
      HttpStatus.CONFLICT, "A taken buy-sell path has no offer on both sides in the current data."),
  /** {@code TRADE_ROUTE_BUILD_START_INVALID} (REQ-TXCH-021). */
  TRADE_ROUTE_BUILD_START_INVALID(
      HttpStatus.BAD_REQUEST,
      "A route is started by hand from a start terminal; the request names none."),
  /** {@code TRADE_ROUTE_HOLD_NOT_ALLOWED} (REQ-TXCH-021). */
  TRADE_ROUTE_HOLD_NOT_ALLOWED(
      HttpStatus.BAD_REQUEST,
      "The earlier cargo can be held only when a step appends exactly one stop."),
  /** {@code TRADE_ROUTE_NOT_FOUND} (REQ-TXCH-021). */
  TRADE_ROUTE_NOT_FOUND(HttpStatus.NOT_FOUND, "No such saved route of the member."),
  /** {@code TRADE_ROUTE_SHARE_NOT_FOUND} (REQ-TXCH-021). */
  TRADE_ROUTE_SHARE_NOT_FOUND(HttpStatus.NOT_FOUND, "The share code opens no route."),
  /** {@code TRADE_ROUTE_NO_FLIGHT} (REQ-TXCH-021). */
  TRADE_ROUTE_NO_FLIGHT(
      HttpStatus.NOT_FOUND, "The member flies no such trade route; read the flight again."),
  /** {@code TRADE_ROUTE_FLIGHT_RUNNING} (REQ-TXCH-021). */
  TRADE_ROUTE_FLIGHT_RUNNING(
      HttpStatus.CONFLICT, "The member flies a trade route already; abandon it first."),
  /** {@code TRADE_ROUTE_TICK_OUT_OF_BOUNDS} (REQ-TXCH-021). */
  TRADE_ROUTE_TICK_OUT_OF_BOUNDS(
      HttpStatus.BAD_REQUEST,
      "The quantity or price does not match the hold, the cash or the cargo aboard.");

  /** The status the refusal is answered with. */
  private final HttpStatus status;

  /** The fixed text a client gets. */
  private final String detail;
}
