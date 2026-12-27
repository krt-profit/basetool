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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTradeSide;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MemberTradePrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MemberTradePrices;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownTrade;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Hands the prices members met on a flight to the shared price ranges (REQ-TRADE-199). */
@Component
@RequiredArgsConstructor
class FlownPrices {

  private final MemberTradePrices prices;

  /**
   * Hands on the prices at a stop the convoy leaves, as far as they are not the planned ones.
   *
   * @param loaded the flight
   * @param stop the position of the stop
   */
  void leave(@NotNull LoadedFlight loaded, int stop) {
    List<MemberTradePrice> met =
        loaded.loadings().stream()
            .filter(loading -> loading.getStopIndex() == stop)
            .map(FlightLoading::job)
            .map(FlownPrices::otherThanPlanned)
            .flatMap(Optional::stream)
            .toList();
    prices.add(loaded.terminals().get(stop), met);
  }

  @NotNull
  private static Optional<MemberTradePrice> otherThanPlanned(@NotNull FlownTrade job) {
    return Optional.ofNullable(job.actual())
        .filter(actual -> actual.price() != job.plannedPrice())
        .map(actual ->
            new MemberTradePrice(
                job.key().commodityId(),
                sideOf(job.key().side()),
                RouteDescriber.money(actual.price())));
  }

  @NotNull
  private static MapTradeSide sideOf(@NotNull TradeSide side) {
    return switch (side) {
      case PURCHASE -> MapTradeSide.BUY;
      case SALE -> MapTradeSide.SELL;
    };
  }
}
