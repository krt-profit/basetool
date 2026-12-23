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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Applies what a member found at the terminals to the offers (REQ-TRADE-059). */
final class MarkedOffers {

  private MarkedOffers() {}

  /**
   * Takes the missing amounts out of the offers.
   *
   * @param offers the offers
   * @param marks what the member found
   * @return the offers without those nothing is left of; the lowest of several marks counts
   */
  @NotNull
  @Unmodifiable
  static List<RouteOffer> of(@NotNull List<RouteOffer> offers, @NotNull List<RouteMark> marks) {
    if (marks.isEmpty()) {
      return offers;
    }
    Map<Offered, Integer> left = new HashMap<>();
    for (RouteMark mark : marks) {
      left.merge(
          new Offered(mark.terminalId(), mark.commodityId(), mark.side()),
          mark.remainingScu(),
          Math::min);
    }
    return offers.stream()
        .map(offer ->
            offer.withScu(
                least(
                    offer.scu(),
                    left.get(new Offered(offer.terminalId(), offer.commodityId(), offer.side())))))
        .filter(offer -> offer.scu() == null || offer.scu() > 0)
        .toList();
  }

  @Nullable
  private static Integer least(@Nullable Integer reported, @Nullable Integer found) {
    if (reported == null || found == null) {
      return found == null ? reported : found;
    }
    return Math.min(reported, found);
  }

  /** What identifies an offer. */
  private record Offered(
      @NotNull UUID terminalId, @NotNull UUID commodityId, @NotNull TradeSide side) {}
}
