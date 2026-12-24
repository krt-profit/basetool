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
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Turns price rows into offers of the engine (REQ-TRADE-004, REQ-TRADE-005, REQ-TRADE-035). An
 * expired row, a side the terminal does not trade, an empty terminal's purchase side and a full
 * terminal's sale side give none.
 *
 * @param rules the age limits and grades
 * @param now the time to judge by
 */
record RouteOffers(@NotNull PriceRules rules, @NotNull Instant now) {

  /** The largest stock or demand of an offer, more than ten of the largest holds carry. */
  static final int MAX_SCU = 1_000_000;

  /** The highest plausible price per SCU in aUEC, which keeps every sum within a {@code long}. */
  private static final BigDecimal MAX_PRICE = BigDecimal.valueOf(1_000_000_000);

  private static final int PRICE_DECIMALS = 2;

  /** The grade of a terminal that has nothing left to sell. */
  private static final int EMPTY = 1;

  /** The grade of a terminal that takes nothing more. */
  private static final int FULL = 7;

  /**
   * Reads the offers of some price rows.
   *
   * @param rows the rows
   * @return their offers in the order of the rows, the purchase first
   */
  @NotNull
  @Unmodifiable
  List<RouteOffer> of(@NotNull List<TradeOfferFacts> rows) {
    return withExpired(rows).stream()
        .filter(offer -> offer.age() != TradePriceAge.EXPIRED)
        .toList();
  }

  /**
   * Reads the offers of some price rows, those too old for a route included. A row without a report
   * time gives none.
   *
   * @param rows the rows
   * @return their offers in the order of the rows, the purchase first
   */
  @NotNull
  @Unmodifiable
  List<RouteOffer> withExpired(@NotNull List<TradeOfferFacts> rows) {
    List<RouteOffer> offers = new ArrayList<>();
    for (TradeOfferFacts row : rows) {
      if (row.reportedAt() != null) {
        TradePriceAge age = rules.limits().ageOf(row.reportedAt(), now);
        Stream.of(purchase(row, age), sale(row, age)).filter(Objects::nonNull).forEach(offers::add);
      }
    }
    return List.copyOf(offers);
  }

  @Nullable
  private RouteOffer purchase(@NotNull TradeOfferFacts row, @NotNull TradePriceAge age) {
    Long price = hundredths(row.purchasePrice());
    Integer stock = reported(row.stock());
    Integer grade = row.stockGrade();
    if (price == null || stock == null || (grade != null && grade <= EMPTY)) {
      return null;
    }
    boolean likely = rules.isPurchaseLikely(age, grade);
    return offer(row, TradeSide.PURCHASE, price, stock, age, likely);
  }

  @Nullable
  private RouteOffer sale(@NotNull TradeOfferFacts row, @NotNull TradePriceAge age) {
    Long price = hundredths(row.salePrice());
    Integer grade = row.saleGrade();
    if (price == null || (grade != null && (grade == PriceRules.NOT_TRADED || grade >= FULL))) {
      return null;
    }
    Integer demand = reported(row.demand());
    return offer(
        row,
        TradeSide.SALE,
        price,
        demand == null ? reported(row.saleStock()) : demand,
        age,
        rules.isSaleLikely(age, grade));
  }

  @NotNull
  private static RouteOffer offer(
      @NotNull TradeOfferFacts row,
      @NotNull TradeSide side,
      long price,
      @Nullable Integer scu,
      @NotNull TradePriceAge age,
      boolean likely) {
    return new RouteOffer(
        row.terminalId(),
        row.commodityId(),
        side,
        price,
        scu,
        age,
        likely,
        Objects.requireNonNull(row.reportedAt()));
  }

  /** Returns a reported amount; UEX states none as zero. */
  @Nullable
  private static Integer reported(@Nullable Long scu) {
    return scu == null || scu <= 0 ? null : (int) Math.min(scu, MAX_SCU);
  }

  @Nullable
  private static Long hundredths(@Nullable BigDecimal price) {
    if (price == null || price.signum() <= 0 || price.compareTo(MAX_PRICE) > 0) {
      return null;
    }
    return price
        .setScale(PRICE_DECIMALS, RoundingMode.HALF_UP)
        .movePointRight(PRICE_DECIMALS)
        .longValueExact();
  }
}
