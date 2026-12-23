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

/** The problem codes of the trade-route module (REQ-API-019, REQ-TXCH-021). */
@RequiredArgsConstructor
public enum TradeRouteProblemCode implements ProblemCode {

  /** The route tool is switched off (REQ-TRADE-168). */
  TRADE_ROUTES_DISABLED(HttpStatus.NOT_FOUND),

  /** An id names nothing the member may use. */
  TRADE_ROUTE_UNKNOWN_REFERENCE(HttpStatus.BAD_REQUEST),

  /** The request asks for more stops than a search plans (REQ-TRADE-033). */
  TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT(HttpStatus.BAD_REQUEST),

  /** The start, the end and the forced terminals cannot all reach each other (REQ-TRADE-029). */
  TRADE_ROUTE_SYSTEM_UNREACHABLE(HttpStatus.BAD_REQUEST);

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
