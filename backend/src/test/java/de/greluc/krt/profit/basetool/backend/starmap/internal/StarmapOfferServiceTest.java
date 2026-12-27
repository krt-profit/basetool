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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapGoodOffers;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapOffer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapOfferReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTradeSide;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The places of a commodity or item by price (REQ-MAP-024). */
class StarmapOfferServiceTest {

  private static final Instant NOW = Instant.parse("2953-06-20T12:00:00Z");
  private static final Instant FRESH = NOW.minus(Duration.ofDays(1));
  private static final Instant STALE = NOW.minus(Duration.ofDays(10));
  private static final Instant EXPIRED = NOW.minus(Duration.ofDays(40));
  private static final UUID GOOD = UUID.randomUUID();
  private static final UUID LORVILLE = UUID.fromString("00000000-0000-4000-8000-000000000001");
  private static final UUID EVERUS = UUID.fromString("00000000-0000-4000-8000-000000000002");
  private static final UUID SERAPHIM = UUID.fromString("00000000-0000-4000-8000-000000000003");
  private static final UUID BAIJINI = UUID.fromString("00000000-0000-4000-8000-000000000004");

  private final MapOfferReader reader = mock(MapOfferReader.class);
  private final StarmapOfferService offers =
      new StarmapOfferService(
          reader,
          new TradePriceLimits(7, 15),
          new StarmapProperties(
              new StarmapProperties.Grouping(100_000),
              new StarmapProperties.Measure(10, 60),
              new StarmapProperties.Shops(30),
              new StarmapProperties.Filter(120)),
          Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  @DisplayName("a better but expired price stands below every price that is not expired")
  void anExpiredPriceStandsBelow() {
    when(reader.commodity(GOOD, MapTradeSide.SELL))
        .thenReturn(
            found(
                offer(LORVILLE, "90", EXPIRED),
                offer(EVERUS, "50", STALE),
                offer(SERAPHIM, "60", FRESH),
                offer(BAIJINI, "95", null)));

    assertThat(offers.commodity(GOOD, MapTradeSide.SELL).orElseThrow().offers())
        .extracting(StarmapOfferDto::placeId, StarmapOfferDto::age)
        .containsExactly(
            tuple(SERAPHIM, TradePriceAge.FRESH),
            tuple(EVERUS, TradePriceAge.STALE),
            tuple(BAIJINI, TradePriceAge.EXPIRED),
            tuple(LORVILLE, TradePriceAge.EXPIRED));
  }

  @Test
  @DisplayName(
      "the average ranks the places, not the last reported price, and an expired one below")
  void theAverageRanksThePlaces() {
    when(reader.commodity(GOOD, MapTradeSide.SELL))
        .thenReturn(
            found(
                offer(LORVILLE, "1000", "1200", FRESH),
                offer(EVERUS, "1080", "1100", STALE),
                offer(SERAPHIM, "1500", "900", EXPIRED)));

    assertThat(offers.commodity(GOOD, MapTradeSide.SELL).orElseThrow().offers())
        .extracting(
            StarmapOfferDto::placeId,
            StarmapOfferDto::price,
            StarmapOfferDto::lastPrice,
            StarmapOfferDto::reportedAt)
        .containsExactly(
            tuple(EVERUS, new BigDecimal("1080"), new BigDecimal("1100"), STALE),
            tuple(LORVILLE, new BigDecimal("1000"), new BigDecimal("1200"), FRESH),
            tuple(SERAPHIM, new BigDecimal("1500"), new BigDecimal("900"), EXPIRED));
  }

  @Test
  @DisplayName("the best price is the lowest to buy, and a place shows its best terminal")
  void aPlaceShowsItsBestTerminal() {
    when(reader.commodity(GOOD, MapTradeSide.BUY))
        .thenReturn(
            found(
                offer(LORVILLE, "10", EXPIRED),
                offer(LORVILLE, "30", FRESH),
                offer(LORVILLE, "20", FRESH),
                offer(EVERUS, "15", FRESH)));

    assertThat(offers.commodity(GOOD, MapTradeSide.BUY).orElseThrow().offers())
        .extracting(StarmapOfferDto::placeId, StarmapOfferDto::price)
        .containsExactly(
            tuple(EVERUS, new BigDecimal("15")), tuple(LORVILLE, new BigDecimal("20")));
  }

  @Test
  @DisplayName("an item ages by the limit of the shops, and an unknown price stands last")
  void anItemAgesByTheShopsLimit() {
    when(reader.item(GOOD))
        .thenReturn(
            found(
                offer(LORVILLE, null, null),
                offer(EVERUS, "5", EXPIRED),
                offer(SERAPHIM, "9", STALE)));

    assertThat(offers.item(GOOD).orElseThrow().offers())
        .extracting(StarmapOfferDto::placeId, StarmapOfferDto::age)
        .containsExactly(
            tuple(SERAPHIM, TradePriceAge.FRESH),
            tuple(EVERUS, TradePriceAge.EXPIRED),
            tuple(LORVILLE, TradePriceAge.EXPIRED));
  }

  @ParameterizedTest
  @EnumSource(MapTerminalKind.class)
  @DisplayName("an item is found where the shop's tab lists it")
  void anItemIsFoundWhereItsShopListsIt(MapTerminalKind kind) {
    when(reader.item(GOOD)).thenReturn(found(new MapOffer(LORVILLE, kind, null, null, null)));

    boolean listed =
        switch (kind) {
          case ITEM, REFINERY, OTHER -> true;
          case COMMODITY, FUEL, VEHICLE_DEALER, VEHICLE_RENTAL -> false;
        };
    assertThat(offers.item(GOOD).orElseThrow().offers()).hasSize(listed ? 1 : 0);
  }

  @Test
  @DisplayName("an unknown good has no answer")
  void anUnknownGoodHasNoAnswer() {
    when(reader.item(GOOD)).thenReturn(Optional.empty());

    assertThat(offers.item(GOOD)).isEmpty();
  }

  private static Optional<MapGoodOffers> found(MapOffer... offers) {
    return Optional.of(new MapGoodOffers("Gold", "Gold", List.of(offers)));
  }

  private static MapOffer offer(UUID place, @Nullable String price, @Nullable Instant reportedAt) {
    return offer(place, price, price, reportedAt);
  }

  private static MapOffer offer(
      UUID place,
      @Nullable String price,
      @Nullable String lastPrice,
      @Nullable Instant reportedAt) {
    return new MapOffer(
        place,
        null,
        price == null ? null : new BigDecimal(price),
        lastPrice == null ? null : new BigDecimal(lastPrice),
        reportedAt);
  }
}
