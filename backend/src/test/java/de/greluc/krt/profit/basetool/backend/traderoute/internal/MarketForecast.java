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
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Estimates fixed at the plan's first-seen time, in hundredths of an aUEC and whole SCU. */
record MarketForecast(
    @NotNull TradeSide side,
    @NotNull Map<PriceRule, Estimate> prices,
    @NotNull Map<SupplyRule, Long> loads) {

  static final int WINDOW = 5;
  private static final int MIN_SAMPLES = 3;

  /** Reference price and two challengers. */
  enum PriceRule {
    EXPECTED,
    LAST,
    MEDIAN
  }

  /** Supply caps that keep the same hold and latest-stock limit. */
  enum SupplyRule {
    LAST,
    LOWER_QUARTILE,
    MINIMUM
  }

  /** A point forecast with the planner's default safety margin applied separately. */
  record Estimate(long price, long cautious) {
    @NotNull
    private static Estimate of(@NotNull RouteOffer offer, long price) {
      RouteOffer point =
          price == offer.price()
              ? offer
              : new RouteOffer(
                  offer.terminalId(),
                  offer.commodityId(),
                  offer.side(),
                  price,
                  offer.scu(),
                  offer.age(),
                  offer.likely(),
                  offer.reportedAt());
      return new Estimate(
          price,
          point.withSafetyMargin(RouteRequestLimits.DEFAULT_SAFETY_MARGIN_PERCENT).cautiousPrice());
    }
  }

  @NotNull
  static MarketForecast at(
      @NotNull RouteOffer offer, @NotNull List<MarketObservation> recent, int hold) {
    return new MarketForecast(
        offer.side(),
        priceEstimates(offer, recent),
        offer.side() == TradeSide.PURCHASE ? loadEstimates(offer, recent, hold) : Map.of());
  }

  @NotNull
  @Unmodifiable
  private static Map<PriceRule, Estimate> priceEstimates(
      @NotNull RouteOffer offer, @NotNull List<MarketObservation> recent) {
    List<Long> prices =
        recent.stream()
            .map(row -> row.price(offer.side()))
            .filter(Objects::nonNull)
            .sorted()
            .toList();
    if (prices.size() < MIN_SAMPLES) {
      return Map.of();
    }
    int middle = prices.size() / 2;
    long median = prices.get(middle);
    if (prices.size() % 2 == 0) {
      median = Math.ceilDiv(Math.addExact(prices.get(middle - 1), median), 2);
    }
    return Map.of(
        PriceRule.EXPECTED,
        Estimate.of(offer, offer.price()),
        PriceRule.LAST,
        Estimate.of(offer, offer.lastPrice()),
        PriceRule.MEDIAN,
        Estimate.of(offer, median));
  }

  @NotNull
  @Unmodifiable
  private static Map<SupplyRule, Long> loadEstimates(
      @NotNull RouteOffer offer, @NotNull List<MarketObservation> recent, int hold) {
    List<Long> stock =
        recent.stream().map(MarketObservation::supply).filter(Objects::nonNull).sorted().toList();
    if (stock.size() < MIN_SAMPLES) {
      return Map.of();
    }
    long cap = Math.min(hold, Objects.requireNonNull(offer.scu()));
    int rank = Math.ceilDiv(stock.size(), 4);
    return Map.of(
        SupplyRule.LAST,
        cap,
        SupplyRule.LOWER_QUARTILE,
        Math.min(cap, stock.get(rank - 1)),
        SupplyRule.MINIMUM,
        Math.min(cap, stock.getFirst()));
  }
}
