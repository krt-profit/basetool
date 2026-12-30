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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Which price rows become offers of the engine (REQ-TRADE-004, REQ-TRADE-005, REQ-TRADE-035). */
class RouteOffersTest {

  private static final Instant NOW = Instant.parse("2954-06-15T12:00:00Z");
  private static final Instant FRESH = NOW.minus(Duration.ofDays(1));
  private static final Instant STALE = NOW.minus(Duration.ofDays(9));
  private static final Instant EXPIRED = NOW.minus(Duration.ofDays(16));
  private static final UUID TERMINAL = UUID.randomUUID();
  private static final UUID COMMODITY = UUID.randomUUID();

  private final RouteOffers offers =
      new RouteOffers(new PriceRules(new TradePriceLimits(7, 15), 3, 5), NOW);

  @Test
  void aRowWithBothSidesIsAPurchaseAndASale() {
    assertThat(offers.of(row("12.345", 40L, 4, "20", 90L, 70L, 2, FRESH)))
        .containsExactly(
            new RouteOffer(
                TERMINAL,
                COMMODITY,
                TradeSide.PURCHASE,
                1235,
                40,
                TradePriceAge.FRESH,
                true,
                FRESH),
            new RouteOffer(
                TERMINAL, COMMODITY, TradeSide.SALE, 2000, 90, TradePriceAge.FRESH, true, FRESH));
  }

  @Test
  void bothSidesCountWithTheAverageAndKeepTheLastReportedPrice() {
    assertThat(offers.of(row("12", "11.505", 40L, 4, "20", "21.004", 90L, 70L, 2, FRESH)))
        .extracting(RouteOffer::price, RouteOffer::cautiousPrice, RouteOffer::lastPrice)
        .containsExactly(tuple(1151L, 1151L, 1200L), tuple(2100L, 2100L, 2000L));
  }

  @ParameterizedTest
  @CsvSource({",", "0,0", "-1,-1"})
  void withoutAnAverageTheLastReportedPriceCounts(
      @Nullable String buyAverage, @Nullable String sellAverage) {
    assertThat(offers.of(row("12", buyAverage, 40L, 4, "20", sellAverage, 90L, 70L, 2, FRESH)))
        .extracting(RouteOffer::price, RouteOffer::lastPrice)
        .containsExactly(tuple(1200L, 1200L), tuple(2000L, 2000L));
  }

  @ParameterizedTest
  @CsvSource({",", "0,0", "-1,-1"})
  void aSideWithoutAPositiveLastPriceIsNotTradedWhateverItsAverage(
      @Nullable String buy, @Nullable String sell) {
    assertThat(offers.of(row(buy, "11", 40L, 4, sell, "21", 90L, 70L, 2, FRESH))).isEmpty();
  }

  @Test
  void anExpiredRowNeverReachesTheEngine() {
    assertThat(offers.of(row("12", 40L, 4, "20", 90L, 70L, 2, EXPIRED))).isEmpty();
    assertThat(offers.of(row("12", 40L, 4, "20", 90L, 70L, 2, null))).isEmpty();
  }

  @Test
  void aStaleRowIsOfferedAndMarked() {
    assertThat(offers.of(row("12", 40L, 4, null, null, null, null, STALE)))
        .singleElement()
        .extracting(RouteOffer::age, RouteOffer::likely)
        .containsExactly(TradePriceAge.STALE, false);
  }

  @ParameterizedTest
  @CsvSource({",4", "0,4", "-3,4", "40,1"})
  void aTerminalWithoutStockOffersNoPurchase(@Nullable Long stock, int grade) {
    assertThat(offers.of(row("12", stock, grade, null, null, null, null, FRESH))).isEmpty();
  }

  @Test
  void aFullTerminalTakesNoSale() {
    assertThat(offers.of(row(null, null, null, "20", 90L, null, 7, FRESH))).isEmpty();
  }

  @Test
  void aSideUexDoesNotTradeIsNoOfferThoughItHasAPrice() {
    assertThat(offers.of(row("12", 40L, 0, "20", 90L, 70L, 0, FRESH))).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({"90,70,90", ",70,70", "0,70,70", ",,", "0,0,"})
  void theReportedDemandCapsASaleAndIsUnknownWithoutAFigure(
      @Nullable Long demand, @Nullable Long stockWanted, @Nullable Integer expected) {
    assertThat(offers.of(row(null, null, null, "20", demand, stockWanted, 3, FRESH)))
        .singleElement()
        .extracting(RouteOffer::scu)
        .isEqualTo(expected);
  }

  @ParameterizedTest
  @CsvSource({"0", "-1", "2000000000"})
  void anImplausiblePriceIsNoOffer(String price) {
    assertThat(offers.of(row(price, 40L, 4, price, 90L, null, 3, FRESH))).isEmpty();
  }

  @Test
  void aStockBeyondEveryHoldIsClamped() {
    assertThat(offers.of(row("12", Long.MAX_VALUE, 4, null, null, null, null, FRESH)))
        .singleElement()
        .extracting(RouteOffer::scu)
        .isEqualTo(RouteOffers.MAX_SCU);
  }

  private static List<TradeOfferFacts> row(
      @Nullable String buy,
      @Nullable Long stock,
      @Nullable Integer buyGrade,
      @Nullable String sell,
      @Nullable Long demand,
      @Nullable Long sellStock,
      @Nullable Integer sellGrade,
      @Nullable Instant reportedAt) {
    return row(buy, null, stock, buyGrade, sell, null, demand, sellStock, sellGrade, reportedAt);
  }

  private static List<TradeOfferFacts> row(
      @Nullable String buy,
      @Nullable String buyAverage,
      @Nullable Long stock,
      @Nullable Integer buyGrade,
      @Nullable String sell,
      @Nullable String sellAverage,
      @Nullable Long demand,
      @Nullable Long sellStock,
      @Nullable Integer sellGrade,
      @Nullable Instant reportedAt) {
    return List.of(
        new TradeOfferFacts(
            TERMINAL,
            COMMODITY,
            decimal(buy),
            decimal(buyAverage),
            stock,
            buyGrade,
            decimal(sell),
            decimal(sellAverage),
            demand,
            sellStock,
            sellGrade,
            reportedAt));
  }

  @Nullable
  private static BigDecimal decimal(@Nullable String value) {
    return value == null ? null : new BigDecimal(value);
  }
}
