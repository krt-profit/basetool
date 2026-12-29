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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeShipShareDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteShare;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

/** The whole aUEC needed to fund each ship of a convoy (REQ-TRADE-022, REQ-TXCH-005). */
class TradeRouteCapitalTest {

  @Test
  void theConvoyAddsEachShipsCapitalAfterRoundingItUp() {
    TradeRouteShare first = share("106.05");
    TradeRouteShare second = share("106.05");
    TradeRouteShare third = share("100.00");

    ExchangeTradeRouteDto result = mapped("312.10", List.of(first, second, third));

    assertThat(result.ships())
        .extracting(ExchangeTradeShipShareDto::capital)
        .containsExactly(107L, 107L, 100L);
    assertThat(result.capital()).isEqualTo(314);
    assertThat(result.profit()).isEqualTo(12);
    assertThat(result.revenue()).isEqualTo(324);
    assertThat(result.ships())
        .extracting(ExchangeTradeShipShareDto::profit)
        .containsExactly(4L, 4L, 4L);
    assertThat(first.capital()).isEqualByComparingTo("106.05");
  }

  @Test
  void aRouteWithoutSharesStillCoversItsStatedCapital() {
    assertThat(mapped("106.05", List.of()).capital()).isEqualTo(107);
  }

  @NotNull
  private static TradeRouteShare share(@NotNull String capital) {
    BigDecimal cost = new BigDecimal(capital);
    BigDecimal profit = new BigDecimal("4.10");
    return new TradeRouteShare(UUID.randomUUID(), cost, cost.add(profit), profit, null, null);
  }

  @NotNull
  private static ExchangeTradeRouteDto mapped(
      @NotNull String capital, @NotNull List<TradeRouteShare> shares) {
    BigDecimal profit =
        shares.stream().map(TradeRouteShare::profit).reduce(BigDecimal.ZERO, BigDecimal::add);
    BigDecimal revenue =
        shares.stream().map(TradeRouteShare::revenue).reduce(BigDecimal.ZERO, BigDecimal::add);
    TradeRoute route =
        new TradeRoute(
            "Route",
            profit,
            null,
            null,
            new BigDecimal(capital),
            revenue,
            null,
            null,
            null,
            false,
            false,
            List.of(),
            List.of(),
            List.of(),
            shares,
            List.of(),
            Set.of(),
            Set.of(),
            null);
    return new TradeRouteMapper(null).route(0, route, List.of());
  }
}
