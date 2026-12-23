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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search;

import static de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.HandMadeMarket.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlaceFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQueries;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Which terminals and commodities a search works with (REQ-TRADE-021 to 025). */
class RouteMarketTest {

  private static final int ORE = 21;
  private static final int WASTE = 22;
  private static final RouteQuery DOCKS_ONLY =
      RouteQueries.with(
          new RoutePlaceFilters(
              Set.of(),
              RoutePlaceFilters.DEFAULT.locationKinds(),
              Set.of(LoadingMode.LOADING_DOCK),
              false,
              false,
              RoutePlaceFilters.DEFAULT.monitoring()));

  private final HandMadeMarket trade =
      new HandMadeMarket()
          .terminal(1, 11, LoadingMode.LOADING_DOCK)
          .terminal(2, 12, LoadingMode.LOADING_DOCK)
          .terminal(3, 13, LoadingMode.AUTO_LOAD)
          .terminal(4, 14, LoadingMode.LOADING_DOCK)
          .sells(1, ORE, 100, 50)
          .buys(2, ORE, 200, 50)
          .buys(3, ORE, 300, 50)
          .sells(4, WASTE, 1, 50);

  @Test
  void aCommodityNobodyBuysAndItsTerminalAreLeftOut() {
    RouteMarket market = RouteMarket.of(DOCKS_ONLY, trade.snapshot());

    assertThat(market.commodities()).extracting(RouteCommodity::id).containsExactly(id(ORE));
    assertThat(market.stops())
        .extracting(stop -> stop.terminal().id())
        .containsExactly(id(1), id(2));
  }

  @Test
  void aForcedTerminalOutsideTheFiltersTradesAndIsMarked() {
    RouteMarket market =
        RouteMarket.of(DOCKS_ONLY.withForcedTerminalIds(Set.of(id(3))), trade.snapshot());

    assertThat(market.stops())
        .filteredOn(StopCandidate::marked)
        .singleElement()
        .satisfies(stop -> {
          assertThat(stop.terminal().id()).isEqualTo(id(3));
          assertThat(stop.sales()).hasSize(1);
        });
  }

  @Test
  void aForcedTerminalWithoutTradeStaysAStop() {
    RouteMarket market =
        RouteMarket.of(DOCKS_ONLY.withForcedTerminalIds(Set.of(id(4))), trade.snapshot());

    assertThat(market.stops())
        .extracting(stop -> stop.terminal().id())
        .containsExactly(id(1), id(2), id(4));
  }

  @Test
  void anExcludedTerminalTradesNothing() {
    RouteMarket market =
        RouteMarket.of(DOCKS_ONLY.withExcludedTerminalIds(Set.of(id(2))), trade.snapshot());

    assertThat(market.stops()).isEmpty();
  }
}
