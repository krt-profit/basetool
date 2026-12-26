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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the trade-route module, bound from {@code traderoute.*} and checked at startup.
 *
 * @param limits how many stops a route has at most
 */
@Validated
@ConfigurationProperties(prefix = "traderoute")
public record TradeRouteProperties(@DefaultValue @NotNull @Valid Limits limits) {

  /**
   * The two stop limits (REQ-TRADE-033). A round trip's return counts towards neither.
   *
   * @param search the most stops a search plans
   * @param route the most stops any route holds, through editing, stored or flown
   */
  public record Limits(
      @DefaultValue("10") @Min(RouteRequestLimits.MIN_STOPS) int search,
      @DefaultValue("10") @Min(RouteRequestLimits.MIN_STOPS) int route) {

    /**
     * Whether every route a search plans fits the route limit; startup fails when it does not.
     *
     * @return {@code true} when the search limit does not exceed the route limit
     */
    @AssertTrue(message = "traderoute.limits.search must not exceed traderoute.limits.route")
    public boolean isSearchWithinRoute() {
      return search <= route;
    }
  }
}
