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

import de.greluc.krt.profit.basetool.backend.kernel.ProblemCode;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;

/**
 * The problem codes of the trade-route module (REQ-API-019, REQ-TXCH-021). The edits of a flight
 * read every one of them as a refusal, so one with a 5xx status is only for a request that changed
 * nothing.
 */
@RequiredArgsConstructor
public enum TradeRouteProblemCode implements ProblemCode {

  /** The route tool is switched off (REQ-TRADE-168). */
  TRADE_ROUTES_DISABLED(HttpStatus.NOT_FOUND),

  /** An id names nothing the member may use. */
  TRADE_ROUTE_UNKNOWN_REFERENCE(HttpStatus.BAD_REQUEST),

  /** The pickers no longer offer a ship type of the request. */
  TRADE_ROUTE_SHIP_NOT_OFFERED(HttpStatus.BAD_REQUEST),

  /** A vehicle of the request is no spaceship. */
  TRADE_ROUTE_SHIP_NO_SPACESHIP(HttpStatus.BAD_REQUEST),

  /** A ship type of the request has no quantum drive. */
  TRADE_ROUTE_SHIP_NO_QUANTUM_DRIVE(HttpStatus.BAD_REQUEST),

  /** The pickers no longer offer a chosen quantum drive. */
  TRADE_ROUTE_SHIP_DRIVE_NOT_OFFERED(HttpStatus.BAD_REQUEST),

  /** A chosen quantum drive does not fit its ship. */
  TRADE_ROUTE_SHIP_DRIVE_NOT_FITTING(HttpStatus.BAD_REQUEST),

  /** Nothing states how much a ship of the request holds (REQ-TRADE-018). */
  TRADE_ROUTE_SHIP_CARGO_UNKNOWN(HttpStatus.BAD_REQUEST),

  /** A ship of the request has no cargo space, by its type or its loadout. */
  TRADE_ROUTE_SHIP_NO_CARGO(HttpStatus.BAD_REQUEST),

  /** A ship is to keep more SCU free than it holds. */
  TRADE_ROUTE_SHIP_RESERVE_ABOVE_CAPACITY(HttpStatus.BAD_REQUEST),

  /** An objective or a time limit needs a quantum drive nothing tells (REQ-TRADE-012). */
  TRADE_ROUTE_DRIVE_UNKNOWN(HttpStatus.BAD_REQUEST),

  /** The start or the end terminal is excluded. */
  TRADE_ROUTE_END_EXCLUDED(HttpStatus.BAD_REQUEST),

  /** The start, the end and the forced terminals are more than the route has stops. */
  TRADE_ROUTE_TOO_MANY_TERMINALS(HttpStatus.BAD_REQUEST),

  /** The request asks for more stops than a search plans (REQ-TRADE-033). */
  TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT(HttpStatus.BAD_REQUEST),

  /** The start, the end and the forced terminals cannot all reach each other (REQ-TRADE-029). */
  TRADE_ROUTE_SYSTEM_UNREACHABLE(HttpStatus.BAD_REQUEST),

  /** The job is unknown, expired or not the caller's on this channel (REQ-TRADE-039). */
  TRADE_ROUTE_JOB_EXPIRED(HttpStatus.NOT_FOUND),

  /** The member started too many jobs within a minute (REQ-TRADE-042). */
  TRADE_ROUTE_BUDGET_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS),

  /** No short search can be taken on, or the exchange already holds its share of them. */
  TRADE_ROUTE_SEARCH_BUSY(HttpStatus.SERVICE_UNAVAILABLE),

  /** The queue for long searches is full. */
  TRADE_ROUTE_LONG_SLOT_FULL(HttpStatus.SERVICE_UNAVAILABLE),

  /** The queue of the edit steps is full. */
  TRADE_ROUTE_FAST_LANE_BUSY(HttpStatus.SERVICE_UNAVAILABLE),

  /** Two edit steps of the member wait or run already (REQ-TRADE-042). */
  TRADE_ROUTE_EDIT_LIMIT_REACHED(HttpStatus.TOO_MANY_REQUESTS),

  /** An edit names a result that holds no route (REQ-TRADE-050). */
  TRADE_ROUTE_BASE_NOT_USABLE(HttpStatus.CONFLICT),

  /** The stops of an edit are too few, too many or not each once (REQ-TRADE-064). */
  TRADE_ROUTE_STOPS_INVALID(HttpStatus.BAD_REQUEST),

  /** The position of a further stop lies outside the route. */
  TRADE_ROUTE_POSITION_INVALID(HttpStatus.BAD_REQUEST),

  /** A mark names a terminal that is not on the route (REQ-TRADE-059). */
  TRADE_ROUTE_MARK_INVALID(HttpStatus.BAD_REQUEST),

  /** A chosen alternative no longer fits the data, the hold or the cash (REQ-TRADE-060). */
  TRADE_ROUTE_PATH_NOT_FITTING(HttpStatus.CONFLICT),

  /** Building a route needs a start terminal. */
  TRADE_ROUTE_BUILD_START_INVALID(HttpStatus.BAD_REQUEST),

  /** Only an edit that appends one stop can hold the earlier cargo (REQ-TRADE-056). */
  TRADE_ROUTE_HOLD_NOT_ALLOWED(HttpStatus.BAD_REQUEST),

  /** The member keeps as many saved routes as a member may. */
  TRADE_ROUTE_SAVED_LIMIT_REACHED(HttpStatus.CONFLICT),

  /** The member flies no route (REQ-TRADE-135). */
  TRADE_ROUTE_NO_FLIGHT(HttpStatus.NOT_FOUND),

  /** The member flies another route already (REQ-TRADE-135). */
  TRADE_ROUTE_FLIGHT_RUNNING(HttpStatus.CONFLICT),

  /** The flight this start began has ended already (REQ-TRADE-135). */
  TRADE_ROUTE_FLIGHT_START_USED(HttpStatus.CONFLICT),

  /** The flight changed while an edit of it was computed (REQ-TRADE-146). */
  TRADE_ROUTE_FLIGHT_CHANGED(HttpStatus.CONFLICT),

  /** A ship cannot have traded that much (REQ-TRADE-139). */
  TRADE_ROUTE_TICK_OUT_OF_BOUNDS(HttpStatus.BAD_REQUEST),

  /** The cargo aboard does not fit what a ship can hold today (REQ-TRADE-133). */
  TRADE_ROUTE_FLIGHT_CARGO_ABOARD(HttpStatus.CONFLICT),

  /**
   * Today's data plans no cargo for the flown stops, so no stored route is made (REQ-TRADE-148).
   */
  TRADE_ROUTE_FLIGHT_NOT_PLANNABLE(HttpStatus.CONFLICT),

  /** The org unit keeps as many routes as a unit may (REQ-TRADE-093). */
  TRADE_ROUTE_UNIT_LIMIT_REACHED(HttpStatus.CONFLICT),

  /** The mission holds as many routes as a mission may (REQ-TRADE-097). */
  TRADE_ROUTE_MISSION_LIMIT_REACHED(HttpStatus.CONFLICT),

  /** A mission unit without a ship cannot join a route's fleet (REQ-TRADE-099). */
  TRADE_ROUTE_FLEET_UNIT_WITHOUT_SHIP(HttpStatus.BAD_REQUEST),

  /** The fleet's ships are no longer the ones the route was computed for (REQ-TRADE-099). */
  TRADE_ROUTE_FLEET_CHANGED(HttpStatus.CONFLICT),

  /**
   * The mission is over, so its routes are neither computed, added to nor flown (REQ-TRADE-197).
   */
  TRADE_ROUTE_MISSION_FINISHED(HttpStatus.CONFLICT);

  /** The status the code is answered with. */
  private final HttpStatus status;

  /**
   * Returns the wire value, which is the constant's name.
   *
   * @return the code string
   */
  @NotNull
  @Override
  public String code() {
    return name();
  }

  /**
   * Returns the status the code is answered with.
   *
   * @return the HTTP status
   */
  @NotNull
  @Override
  public HttpStatus status() {
    return status;
  }
}
