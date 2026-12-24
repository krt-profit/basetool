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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * The trade-route family of the backend's exchange surface (REQ-TXCH-001): every path at or below
 * {@value #PATH}, which closes with the switch of the route tool.
 */
public final class TradeRouteExchangeRoutes {

  /** The root of the trade-route family below the relay prefix. */
  public static final String PATH = "/api/v1/exchange/trade-routes";

  /** The trade-route family as a pattern, matched against the decoded path segments. */
  private static final PathPattern FAMILY = PathPatternParser.defaultInstance.parse(PATH + "/**");

  /** Not instantiable. */
  private TradeRouteExchangeRoutes() {}

  /**
   * Tells whether a path belongs to the trade-route family, judged on the decoded segments as
   * request mapping matches them, so a percent-encoded spelling is in the family too.
   *
   * @param path a raw request URI, or {@code null}
   * @return {@code true} for {@value #PATH} and every path below it
   */
  @Contract(value = "null -> false", pure = true)
  public static boolean isTradeRoute(@Nullable String path) {
    return path != null && FAMILY.matches(PathContainer.parsePath(path));
  }
}
