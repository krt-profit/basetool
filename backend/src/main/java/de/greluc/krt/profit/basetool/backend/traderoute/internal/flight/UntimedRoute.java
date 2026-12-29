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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLeg;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteShare;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** Takes every time out of a route, since a history tells no speed (REQ-TRADE-150). */
final class UntimedRoute {

  private UntimedRoute() {}

  /**
   * Copies a route without the times of its stops, its legs and the whole.
   *
   * @param route the route
   * @return the copy, without marks and without the comparison with an earlier route
   */
  @NotNull
  static TradeRoute of(@NotNull TradeRoute route) {
    return new TradeRoute(
        route.title(),
        route.profit(),
        null,
        null,
        route.capital(),
        route.revenue(),
        route.cautious().withProfitPerHour(null),
        route.runsCovered(),
        route.oldestPriceAt(),
        route.estimated(),
        route.roundTrip(),
        route.stops().stream().map(UntimedRoute::of).toList(),
        route.legs().stream().map(UntimedRoute::of).toList(),
        route.lots(),
        route.ships().stream().map(UntimedRoute::of).toList(),
        List.of(),
        route.removedTerminalIds(),
        route.missingForcedTerminalIds(),
        null);
  }

  @NotNull
  private static TradeRouteStop of(@NotNull TradeRouteStop stop) {
    return stop.withOverheadSeconds(0).withSurchargeSeconds(0).withLoadingSeconds(0);
  }

  /** The detour of a leg is a time too. */
  @NotNull
  private static TradeRouteLeg of(@NotNull TradeRouteLeg leg) {
    return new TradeRouteLeg(
        null, leg.metres(), leg.gap(), leg.estimates(), leg.points(), leg.sections(), null);
  }

  @NotNull
  private static TradeRouteShare of(@NotNull TradeRouteShare share) {
    return new TradeRouteShare(
        share.shipTypeId(),
        share.capital(),
        share.revenue(),
        share.profit(),
        null,
        share.cautious().withProfitPerHour(null));
  }
}
