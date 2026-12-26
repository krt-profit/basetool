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
  TRADE_ROUTE_DAILY_CAP(
      HttpStatus.TOO_MANY_REQUESTS,
      "The member started the most route jobs through this client allowed for this "
          + "UTC day; start again after Retry-After."),
  TRADE_ROUTE_BUDGET_EXCEEDED(
      HttpStatus.TOO_MANY_REQUESTS,
      "The member started too many route jobs in a minute, web and clients together; "
          + "retry after Retry-After."),
  TRADE_ROUTE_SEARCH_BUSY(
      HttpStatus.SERVICE_UNAVAILABLE,
      "The search slot of the connected applications is taken; retry after Retry-After."),
  TRADE_ROUTE_LONG_SLOT_FULL(
      HttpStatus.SERVICE_UNAVAILABLE,
      "Too many large searches wait already; retry after Retry-After."),
  TRADE_ROUTE_FAST_LANE_BUSY(
      HttpStatus.SERVICE_UNAVAILABLE, "Too many edit steps wait already; retry after Retry-After."),
  TRADE_ROUTE_EDIT_LIMIT_REACHED(
      HttpStatus.TOO_MANY_REQUESTS,
      "Two edit steps of the member wait or run already; retry after Retry-After."),
  TRADE_ROUTE_SAVED_LIMIT_REACHED(
      HttpStatus.CONFLICT,
      "The member keeps the most saved routes already; delete one first; nothing was saved."),
  TRADE_ROUTE_JOB_EXPIRED(
      HttpStatus.NOT_FOUND, "No such route job, or it expired; start it again."),
  TRADE_ROUTE_BASE_NOT_USABLE(
      HttpStatus.CONFLICT, "The named job result is no route a step or a save can use."),
  TRADE_ROUTE_UNKNOWN_REFERENCE(
      HttpStatus.BAD_REQUEST,
      "The reference the pointer names matches no known row; read the catalogue again."),
  TRADE_ROUTE_SHIP_NOT_OFFERED(
      HttpStatus.BAD_REQUEST, "A ship type of the request is no longer offered."),
  TRADE_ROUTE_SHIP_NO_SPACESHIP(
      HttpStatus.BAD_REQUEST, "A vehicle of the request is no spaceship."),
  TRADE_ROUTE_SHIP_NO_QUANTUM_DRIVE(
      HttpStatus.BAD_REQUEST, "A ship of the request has no quantum drive."),
  TRADE_ROUTE_SHIP_DRIVE_NOT_OFFERED(
      HttpStatus.BAD_REQUEST, "A chosen quantum drive is no longer offered."),
  TRADE_ROUTE_SHIP_DRIVE_NOT_FITTING(
      HttpStatus.BAD_REQUEST, "A chosen quantum drive does not fit its ship."),
  TRADE_ROUTE_SHIP_CARGO_UNKNOWN(
      HttpStatus.BAD_REQUEST, "Nothing states how much a ship of the request holds."),
  TRADE_ROUTE_SHIP_NO_CARGO(HttpStatus.BAD_REQUEST, "A ship of the request has no room for cargo."),
  TRADE_ROUTE_SHIP_RESERVE_ABOVE_CAPACITY(
      HttpStatus.BAD_REQUEST, "A ship is to keep more SCU free than it holds."),
  TRADE_ROUTE_DRIVE_UNKNOWN(
      HttpStatus.BAD_REQUEST,
      "The objective or the time limit needs a quantum drive nothing tells."),
  TRADE_ROUTE_END_EXCLUDED(
      HttpStatus.BAD_REQUEST, "The start or the end terminal is excluded as well."),
  TRADE_ROUTE_TOO_MANY_TERMINALS(
      HttpStatus.BAD_REQUEST,
      "The start, the end and the forced terminals are more than the route has stops."),
  TRADE_ROUTE_STOPS_INVALID(
      HttpStatus.BAD_REQUEST,
      "The stop sequence is too short or too long, names a terminal twice or repeats "
          + "a round trip's return."),
  TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT(
      HttpStatus.BAD_REQUEST, "The number of stops lies above the search limit."),
  TRADE_ROUTE_SYSTEM_UNREACHABLE(
      HttpStatus.BAD_REQUEST,
      "The start, end and forced terminals cannot all reach each other; starSystems "
          + "names the systems out of reach."),
  TRADE_ROUTE_POSITION_INVALID(HttpStatus.BAD_REQUEST, "The position lies outside the route."),
  TRADE_ROUTE_MARK_INVALID(
      HttpStatus.BAD_REQUEST, "A mark names a terminal that is not on the route."),
  TRADE_ROUTE_PATH_NOT_FITTING(
      HttpStatus.CONFLICT, "A taken buy-sell path has no offer on both sides in the current data."),
  TRADE_ROUTE_BUILD_START_INVALID(
      HttpStatus.BAD_REQUEST,
      "A route is started by hand from a start terminal; the request names none."),
  TRADE_ROUTE_HOLD_NOT_ALLOWED(
      HttpStatus.BAD_REQUEST,
      "The earlier cargo can be held only when a step appends exactly one stop."),
  TRADE_ROUTE_NOT_FOUND(HttpStatus.NOT_FOUND, "No such saved route of the member."),
  TRADE_ROUTE_SHARE_NOT_FOUND(HttpStatus.NOT_FOUND, "The share code opens no route."),
  TRADE_ROUTE_NO_FLIGHT(
      HttpStatus.NOT_FOUND, "The member flies no such trade route; read the flight again."),
  TRADE_ROUTE_FLIGHT_RUNNING(
      HttpStatus.CONFLICT, "The member flies a trade route already; abandon it first."),
  TRADE_ROUTE_FLIGHT_START_USED(
      HttpStatus.CONFLICT, "The flight of this start has ended; a new start needs a new id."),
  TRADE_ROUTE_TICK_OUT_OF_BOUNDS(
      HttpStatus.BAD_REQUEST,
      "The quantity or price does not match the hold, the cash or the cargo aboard.");

  /** The status the refusal is answered with. */
  private final HttpStatus status;

  /** The fixed text a client gets. */
  private final String detail;
}
