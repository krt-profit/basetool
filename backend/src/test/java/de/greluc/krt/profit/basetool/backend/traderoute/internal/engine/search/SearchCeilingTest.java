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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingTimes;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What the search leaves out because it cannot reach a value really cannot (ADR-0472). */
class SearchCeilingTest {

  private static final int MARKETS = 6;
  private static final int ORDERS = 60;
  private static final int TERMINALS = 9;

  /** How much better than it is a route is asked to be. */
  private static final double MORE = 2;

  @ParameterizedTest(name = "{0}, {1} ships, limited cash {2}, round trip {3}")
  @CsvSource({
    "MAX_PROFIT, 1, true, false",
    "MAX_PROFIT, 3, true, true",
    "PROFIT_PER_HOUR, 1, false, false",
    "PROFIT_PER_HOUR, 1, true, true",
    "PROFIT_PER_HOUR, 10, false, false",
    "PROFIT_PER_HOUR, 3, true, false",
    "FASTEST, 1, true, false",
    "FASTEST, 3, false, true"
  })
  @DisplayName("no order is left out at its own value, many are at a higher one")
  void noOrderIsLeftOutAtItsOwnValue(
      RouteObjective objective, int ships, boolean limited, boolean roundTrip) {
    int asked = 0;
    int leftOut = 0;
    for (int i = 0; i < MARKETS; i++) {
      SplittableRandom random = new SplittableRandom(i);
      List<RouteShip> fleet =
          IntStream.range(0, ships).mapToObj(_ -> RouteInstances.ship(random, limited)).toList();
      Search search =
          new Search(
              RouteInstances.query(fleet, 4, roundTrip, objective),
              RouteInstances.market(500 + i, TERMINALS, 12));
      for (int attempt = 0; attempt < ORDERS; attempt++) {
        StopOrder order = search.order(random);
        if (search.evaluator().bound(order).isEmpty()) {
          continue;
        }
        EvaluatedRoute route =
            search.evaluator().evaluate(order, RouteGoal.NO_ANSWER).orElseThrow();
        if (route.value() == RouteGoal.NO_ANSWER || !search.isBusy(route)) {
          continue;
        }
        RouteEvaluator fresh = search.evaluator();
        assertThat(fresh.mayReach(order, route.value())).as("%s of market %d", order, i).isTrue();
        assertThat(fresh.evaluate(order, route.value()))
            .as("%s of market %d", order, i)
            .contains(route);
        asked++;
        double more =
            objective == RouteObjective.FASTEST ? route.value() / MORE : route.value() * MORE;
        leftOut += fresh.mayReach(order, more) ? 0 : 1;
      }
    }
    assertThat(asked).as("routes").isGreaterThan(20);
    assertThat(leftOut).as("orders left out at a higher value").isGreaterThan(asked / 2);
  }

  private static HandMadeMarket competingTrades() {
    return competingTrades(1);
  }

  private static HandMadeMarket competingTrades(int sellers) {
    HandMadeMarket market = new HandMadeMarket();
    for (int seller = 1; seller <= sellers; seller++) {
      int buyer = seller + sellers;
      market
          .terminal(seller, seller, LoadingMode.AUTO_LOAD)
          .terminal(buyer, buyer, LoadingMode.AUTO_LOAD)
          .sells(seller, 100, 1_000, 2)
          .buys(buyer, 100, 2_000, 2)
          .sells(seller, 200, 900, 2)
          .buys(buyer, 200, 1_790, 2);
    }
    return market;
  }

  private static RouteQuery convoy() {
    RouteShip ship = RouteInstances.ship(2, 900L);
    return RouteInstances.query(List.of(ship, ship), 2, false, RouteObjective.MAX_PROFIT);
  }

  @Test
  void aRoundedPoolDoesNotBoundWhatEachShipCanEarnWithAnotherTrade() {
    RouteQuery query = RouteInstances.within(convoy(), Duration.ofMinutes(45));
    RouteGround ground = RouteGround.of(query, competingTrades().snapshot(), HandMadeMarket.legs());
    RouteEvaluator evaluator = ground.evaluator();
    StopOrder order = ground.market().orderOf(List.of(id(1), id(2)));

    EvaluatedRoute pooled = evaluator.evaluate(order, RouteGoal.NO_ANSWER).orElseThrow();
    EvaluatedRoute paid = evaluator.payable(pooled);

    assertThat(pooled.profit()).isEqualTo(100_000);
    assertThat(paid.profit()).isEqualTo(178_000);
    assertThat(paid.plans())
        .allSatisfy(plan ->
            assertThat(plan.lots())
                .singleElement()
                .satisfies(lot -> assertThat(lot.scu()).isOne()));
    assertThat(evaluator.bound(order).orElseThrow()).isGreaterThanOrEqualTo(paid.value());
  }

  @Test
  void aTimedConvoyNeedsNoExtraPairsForATwoStopRoute() {
    RouteQuery query = RouteInstances.within(convoy(), Duration.ofMinutes(45));
    SearchEffort noExtraPairs = new SearchEffort(1, 1, 1, 0, 0);
    SearchResult result =
        new RouteSearch(
                query,
                competingTrades().snapshot(),
                HandMadeMarket.legs(),
                noExtraPairs,
                () -> false)
            .run(_ -> {});

    assertThat(result.routes())
        .singleElement()
        .satisfies(route -> assertThat(route.profit()).isEqualTo(178_000));
  }

  @ParameterizedTest
  @CsvSource({"800, false, 280000", "825, true, 290000"})
  void aTimedConvoyFindsTwoLinkedTradesBehindMoreProfitableStandalonePairs(
      int finalPrice, boolean strongerReturn, long profit) {
    int sellers = 7;
    int start = 2 * sellers + 1;
    int middle = start + 1;
    int end = middle + 1;
    HandMadeMarket market =
        competingTrades(sellers)
            .terminal(start, start, LoadingMode.AUTO_LOAD)
            .terminal(middle, middle, LoadingMode.AUTO_LOAD)
            .terminal(end, end, LoadingMode.AUTO_LOAD)
            .sells(start, 300, 450, 4)
            .buys(middle, 300, 800, 4)
            .sells(middle, 400, 450, 4)
            .buys(end, 400, finalPrice, 4);
    if (strongerReturn) {
      market.sells(middle, 500, 450, 4).buys(start, 500, 850, 4);
    }
    RouteQuery query = RouteInstances.within(convoy().withMaxStops(3), Duration.ofMinutes(45));

    SearchResult result =
        new RouteSearch(
                query, market.snapshot(), HandMadeMarket.legs(), SearchEffort.THOROUGH, () -> false)
            .run(_ -> {});

    RoutePlan best = result.routes().getFirst();
    assertThat(best.profit()).isEqualTo(profit);
    assertThat(best.stops())
        .extracting(PlannedStop::terminalId)
        .containsExactly(id(start), id(middle), id(end));
  }

  @Test
  void aHigherRoundedPoolDoesNotHideTheBestPayablePair() {
    HandMadeMarket market = competingTrades();
    for (int seller = 3; seller <= 4; seller++) {
      int buyer = seller + 2;
      market
          .terminal(seller, seller, LoadingMode.AUTO_LOAD)
          .terminal(buyer, buyer, LoadingMode.AUTO_LOAD)
          .sells(seller, 300, 2_000, 2)
          .buys(buyer, 300, 5_000, 2)
          .sells(seller, 400, 900, 2)
          .buys(buyer, 400, 1_650, 2);
    }
    SearchEffort effort = new SearchEffort(1, 1, 1, 0, 1);

    SearchResult result =
        new RouteSearch(convoy(), market.snapshot(), HandMadeMarket.legs(), effort, () -> false)
            .run(_ -> {});

    assertThat(result.routes())
        .singleElement()
        .satisfies(route -> assertThat(route.profit()).isEqualTo(178_000));
  }

  /** What a search is made of. */
  private record Search(RouteQuery query, RouteMarket market, RouteClock clock) {

    private Search(RouteQuery query, RouteInstances.Market data) {
      RouteMarket market = RouteMarket.of(query, data.snapshot());
      this(
          query,
          market,
          new RouteClock(
              query,
              market,
              new LoadingTimes(data.snapshot().loading(), query.places().loadingModes()),
              data.legs()));
    }

    private RouteEvaluator evaluator() {
      return new RouteEvaluator(query, market, clock, RouteGoal.of(query), Set.of());
    }

    private StopOrder order(SplittableRandom random) {
      StopOrder order = StopOrder.EMPTY;
      int size = random.nextInt(2, 5);
      while (order.size() < size) {
        int stop = random.nextInt(market.stops().size());
        order = order.contains(stop) ? order : order.insert(order.size(), stop);
      }
      return order;
    }

    private boolean isBusy(EvaluatedRoute route) {
      return IntStream.range(0, route.order().size())
          .allMatch(position -> clock.tradesAt(route, position));
    }
  }
}
