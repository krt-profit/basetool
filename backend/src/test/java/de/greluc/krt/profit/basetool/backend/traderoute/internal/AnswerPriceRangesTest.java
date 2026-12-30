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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceRange;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceRange.Side;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceRange.State;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceRanges;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoutePriceRange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTrade;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The price ranges an answer tells (REQ-TRADE-199). */
class AnswerPriceRangesTest {

  private static final Instant NOW = Instant.parse("2954-06-15T12:00:00Z");
  private static final Instant PATCHED = Instant.parse("2954-06-01T12:00:00Z");
  private static final Side BUY = new Side(State.MOVED, BigDecimal.ONE, BigDecimal.TWO);
  private static final Side SELL = new Side(State.UNMOVED, BigDecimal.TEN, BigDecimal.TEN);

  private final TradePriceRanges stored = mock(TradePriceRanges.class);
  private final AnswerPriceRanges ranges =
      new AnswerPriceRanges(stored, _ -> Optional.of(PATCHED), Clock.fixed(NOW, ZoneOffset.UTC));
  private final TradeRoute route = new RandomRoutes().route();

  @Test
  void eachTradeGetsTheRangeOfItsTerminalCommodityAndSide() {
    TradeRouteStop first = route.stops().getFirst();
    TradeRouteTrade sale = first.trades().getFirst();
    when(stored.at(
            route.stops().stream().map(TradeRouteStop::terminalId).collect(Collectors.toSet()),
            PATCHED))
        .thenReturn(
            List.of(new TradePriceRange(first.terminalId(), sale.commodityId(), BUY, SELL, true)));

    TradeRoute told = ranges.in(route, AnswerStops::route);

    assertThat(told.stops().getFirst().trades().getFirst().priceRange())
        .isEqualTo(new TradeRoutePriceRange(State.UNMOVED, BigDecimal.TEN, BigDecimal.TEN, true));
    assertThat(told.stops().stream().flatMap(stop -> stop.trades().stream()).skip(1))
        .extracting(TradeRouteTrade::priceRange)
        .containsOnlyNulls();
    assertThat(told.withStops(route.stops())).isEqualTo(route);
  }

  @Test
  void aRangeAStoredRouteCarriesIsReplacedByTodays() {
    when(stored.at(anySet(), any())).thenReturn(List.of());
    TradeRoute old =
        AnswerStops.route(
            route,
            stop ->
                stop.withTrades(
                    stop.trades().stream()
                        .map(trade ->
                            trade.withPriceRange(
                                new TradeRoutePriceRange(State.UNKNOWN, null, null, false)))
                        .toList()));

    assertThat(ranges.in(old, AnswerStops::route)).isEqualTo(route);
  }

  @Test
  void anAnswerWithoutATradeAsksForNothing() {
    TradeRoute empty = AnswerStops.route(route, stop -> stop.withTrades(List.of()));

    assertThat(ranges.in(empty, AnswerStops::route)).isEqualTo(empty);
    verifyNoInteractions(stored);
  }
}
