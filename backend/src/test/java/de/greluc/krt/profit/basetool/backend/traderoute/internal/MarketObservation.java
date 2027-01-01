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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** One public quote as known on receipt, with no destination inventory or member data. */
record MarketObservation(
    @NotNull UUID terminalId,
    @NotNull UUID materialId,
    long observationId,
    @NotNull Instant firstSeenAt,
    @Nullable Instant reportedAt,
    @Nullable String liveVersion,
    @Nullable Instant liveSince,
    @Nullable String gameVersion,
    @Nullable BigDecimal priceBuy,
    @Nullable BigDecimal priceBuyAvg,
    @Nullable Long scuBuy,
    @Nullable Integer inventoryGradeBuy,
    @Nullable BigDecimal priceSell,
    @Nullable BigDecimal priceSellAvg,
    @Nullable Long scuSell,
    @Nullable Integer inventoryGradeSell) {

  private static final PriceRules RULES =
      BoundProperties.defaults(TradeRouteProperties.class)
          .priceRules(BoundProperties.defaults(TradePriceLimits.class));
  private static final int EMPTY = 1;
  private static final int FULL = 7;

  // PostgreSQL sorts UUIDs as unsigned bytes, unlike UUID.compareTo.
  static final Comparator<MarketObservation> ORDER =
      Comparator.comparing((MarketObservation row) -> row.terminalId.toString())
          .thenComparing(row -> row.materialId.toString())
          .thenComparing(MarketObservation::firstSeenAt)
          .thenComparingLong(MarketObservation::observationId);

  boolean timed() {
    return liveVersion != null
        && !liveVersion.isBlank()
        && liveSince != null
        && reportedAt != null
        && !reportedAt.isBefore(liveSince)
        && !reportedAt.isAfter(firstSeenAt)
        && (gameVersion == null || gameVersion.equals(liveVersion));
  }

  boolean sameSeries(@NotNull MarketObservation next) {
    return terminalId.equals(next.terminalId)
        && materialId.equals(next.materialId)
        && liveVersion != null
        && liveVersion.equals(next.liveVersion)
        && liveSince != null
        && liveSince.equals(next.liveSince);
  }

  @NotNull
  @Unmodifiable
  List<RouteOffer> offers() {
    var facts =
        new TradeOfferFacts(
            terminalId,
            materialId,
            priceBuy,
            priceBuyAvg,
            scuBuy,
            inventoryGradeBuy,
            priceSell,
            priceSellAvg,
            scuSell,
            null,
            inventoryGradeSell,
            reportedAt);
    return new RouteOffers(RULES, firstSeenAt).of(List.of(facts));
  }

  boolean expiredAt(@NotNull Instant decision) {
    return RULES.limits().ageOf(reportedAt, decision) == TradePriceAge.EXPIRED;
  }

  /** A price observation can exist even when the last unit is gone. */
  @Nullable
  Long price(@NotNull TradeSide side) {
    return switch (side) {
      case PURCHASE -> quotedPrice(priceBuy, inventoryGradeBuy);
      case SALE -> quotedPrice(priceSell, inventoryGradeSell);
    };
  }

  @Nullable
  private static Long quotedPrice(@Nullable BigDecimal price, @Nullable Integer grade) {
    if (price == null
        || price.signum() <= 0
        || price.compareTo(RouteOffers.MAX_PRICE) > 0
        || !known(grade)) {
      return null;
    }
    long cents = RouteOffers.hundredths(price);
    return cents > 0 ? cents : null;
  }

  @Nullable
  Long supply() {
    if (!known(inventoryGradeBuy)) {
      return null;
    }
    if (inventoryGradeBuy == EMPTY) {
      return 0L;
    }
    return scuBuy != null && scuBuy >= 0 ? scuBuy : null;
  }

  private static boolean known(@Nullable Integer grade) {
    return grade != null && grade >= EMPTY && grade <= FULL;
  }
}
