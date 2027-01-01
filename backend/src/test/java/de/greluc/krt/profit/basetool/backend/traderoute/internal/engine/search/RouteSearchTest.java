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
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** What every route of a search keeps, whatever its length (REQ-TRADE-020 to REQ-TRADE-037). */
class RouteSearchTest {

  private static final SearchEffort EFFORT = new SearchEffort(5, 6, 10, 2, 8);

  private final RouteInstances.Market market = RouteInstances.market(4, 14, 14);
  private final RouteQuery free =
      RouteInstances.query(
          List.of(RouteInstances.ship(400, null)), 5, false, RouteObjective.MAX_PROFIT);

  @ParameterizedTest
  @EnumSource
  void theSameRequestGivesTheSameRoutesOnEveryRun(RouteObjective objective) {
    RouteQuery query =
        RouteInstances.query(List.of(RouteInstances.ship(400, 300_000L)), 5, true, objective);

    List<RoutePlan> first = routes(query);

    assertThat(first).isNotEmpty();
    assertThat(routes(query)).isEqualTo(first);
  }

  @Test
  void aStopThatOnlyTradesWithSeparateHoldsCanWin() {
    var market =
        new HandMadeMarket()
            .terminal(1, 11, LoadingMode.AUTO_LOAD)
            .terminal(2, 12, LoadingMode.AUTO_LOAD)
            .terminal(3, 13, LoadingMode.AUTO_LOAD)
            .sells(1, 100, 1, 5)
            .sells(1, 101, 1, 5)
            .sells(1, 102, 1, 9)
            .buys(2, 100, 11, 5)
            .buys(2, 101, 10, 5)
            .buys(3, 102, 9, 9);
    var request =
        RouteInstances.through(
            RouteInstances.query(
                List.of(RouteInstances.ship(9, null), RouteInstances.ship(1, null)),
                3,
                false,
                RouteObjective.MAX_PROFIT),
            HandMadeMarket.id(1),
            null,
            Set.of());
    var limited = request.withCommodities(request.commodities().withMaxDistinctCommodities(1));
    var routes =
        new RouteSearch(limited, market.snapshot(), HandMadeMarket.legs(), EFFORT, () -> false)
            .run(_ -> {})
            .routes();
    assertThat(routes.getFirst().profit()).isEqualTo(8200L);
    assertThat(routes.getFirst().stops()).hasSize(3);
  }

  @Test
  void aLimitedShipChoosesBeforeTheBudgetPlanIsRounded() {
    var market =
        new HandMadeMarket()
            .terminal(1, 11, LoadingMode.AUTO_LOAD)
            .terminal(2, 12, LoadingMode.AUTO_LOAD)
            .sells(1, 100, 6, 1)
            .sells(1, 101, 5, 2)
            .buys(2, 100, 15, 1)
            .buys(2, 101, 12, 2);
    var request =
        RouteInstances.query(
            List.of(RouteInstances.ship(3, 10L)), 2, false, RouteObjective.MAX_PROFIT);
    var limited = request.withCommodities(request.commodities().withMaxDistinctCommodities(1));
    var routes =
        new RouteSearch(limited, market.snapshot(), HandMadeMarket.legs(), EFFORT, () -> false)
            .run(_ -> {})
            .routes();
    assertThat(routes).extracting(RoutePlan::profit).containsExactly(1400L);
  }

  @Test
  void aConvoyRanksRoutesByTheCargoThatFitsItsIndividualHolds() {
    var market =
        new HandMadeMarket()
            .terminal(1, 11, LoadingMode.AUTO_LOAD)
            .terminal(2, 12, LoadingMode.AUTO_LOAD)
            .terminal(3, 13, LoadingMode.AUTO_LOAD)
            .sells(1, 100, 1, 5)
            .sells(1, 101, 1, 5)
            .sells(1, 102, 1, 10)
            .buys(2, 100, 4, 5)
            .buys(2, 101, 3, 5)
            .buys(3, 102, 3, 10);
    var request =
        RouteInstances.query(
            List.of(RouteInstances.ship(9, null), RouteInstances.ship(1, null)),
            2,
            false,
            RouteObjective.MAX_PROFIT);
    var limited = request.withCommodities(request.commodities().withMaxDistinctCommodities(1));
    var routes =
        new RouteSearch(limited, market.snapshot(), HandMadeMarket.legs(), EFFORT, () -> false)
            .run(_ -> {})
            .routes();
    assertThat(routes).extracting(RoutePlan::profit).containsExactly(2000L, 1700L);
    var free = request.withCommodities(request.commodities().withMaxDistinctCommodities(0));
    assertThat(
            new RouteSearch(free, market.snapshot(), HandMadeMarket.legs(), EFFORT, () -> false)
                .run(_ -> {})
                .routes()
                .getFirst()
                .profit())
        .isEqualTo(2500L);
  }

  @Test
  void anAlternativeStopsAtOtherTerminalsThanEveryBetterRoute() {
    List<Set<UUID>> terminals =
        routes(free).stream().map(plan -> Set.copyOf(new HashSet<>(stops(plan)))).toList();

    assertThat(terminals).hasSize(EFFORT.answers()).doesNotHaveDuplicates();
  }

  @Test
  void aRouteKeepsToItsLengthAndStopsNowhereTwice() {
    assertThat(routes(free))
        .allSatisfy(plan -> assertThat(stops(plan)).hasSizeBetween(2, 5).doesNotHaveDuplicates());
  }

  @Test
  void aRoundTripEndsWhereItStartsAndItsReturnDoesNotCount() {
    RouteQuery round = RouteInstances.query(free.ships(), 3, true, RouteObjective.MAX_PROFIT);

    assertThat(routes(round))
        .isNotEmpty()
        .allSatisfy(plan -> {
          List<UUID> stops = stops(plan);
          assertThat(stops).hasSizeBetween(3, 4);
          assertThat(stops.getLast()).isEqualTo(stops.getFirst());
          assertThat(stops.subList(1, stops.size())).doesNotHaveDuplicates();
          assertThat(plan.stops().getLast().overheadSeconds()).isZero();
        });
  }

  @Test
  void startEndAndForcedTerminalsAreStopsAtTheirPlaces() {
    List<UUID> ids = market.terminalIds();
    RouteQuery named =
        RouteInstances.through(free, ids.get(9), ids.get(2), Set.of(ids.get(5), ids.get(7)));

    assertThat(routes(named))
        .isNotEmpty()
        .allSatisfy(plan -> {
          assertThat(stops(plan)).contains(ids.get(5), ids.get(7));
          assertThat(stops(plan).getFirst()).isEqualTo(ids.get(9));
          assertThat(stops(plan).getLast()).isEqualTo(ids.get(2));
        });
  }

  @Test
  void asManyForcedTerminalsAsStopsLeaveOnlyTheirOrderOpen() {
    Set<UUID> forced = Set.copyOf(market.terminalIds().subList(3, 8));

    List<RoutePlan> found = routes(RouteInstances.through(free, null, null, forced));

    assertThat(found).hasSize(1);
    assertThat(stops(found.getFirst())).containsExactlyInAnyOrderElementsOf(forced);
  }

  @Test
  void pinnedStopsKeepTheirPositions() {
    List<UUID> ids = market.terminalIds();
    RouteQuery pinned =
        RouteInstances.through(free, null, null, Set.of(ids.get(5)))
            .withPinnedPositions(Map.of(ids.get(9), 1, ids.get(2), 3));

    assertThat(routes(pinned))
        .isNotEmpty()
        .allSatisfy(plan -> {
          assertThat(stops(plan)).contains(ids.get(5));
          assertThat(stops(plan).get(1)).isEqualTo(ids.get(9));
          assertThat(stops(plan).get(3)).isEqualTo(ids.get(2));
        });
  }

  @Test
  void aRouteWithEveryStopPinnedStaysAsItIs() {
    List<UUID> stops = market.terminalIds().subList(2, 7);
    Map<UUID, Integer> positions = new HashMap<>();
    stops.forEach(stop -> positions.put(stop, positions.size()));

    assertThat(routes(free.withPinnedPositions(positions)))
        .singleElement()
        .satisfies(plan -> assertThat(stops(plan)).isEqualTo(stops));
  }

  @Test
  void aSearchFromAGivenRouteStartsWithItAndEndsNoWorse() {
    SearchEffort hasty = new SearchEffort(1, 1, 1, 0, 1);
    List<UUID> stops = stops(routes(free).getFirst());
    long given = routes(free).getFirst().profit();
    List<RoutePlan> improved = new ArrayList<>();

    List<RoutePlan> found =
        new RouteSearch(free, market.snapshot(), market.legs(), hasty, () -> false)
            .startingFrom(stops)
            .run(improved::add)
            .routes();

    assertThat(stops(improved.getFirst())).isEqualTo(stops);
    assertThat(found.getFirst().profit()).isGreaterThanOrEqualTo(given);
  }

  @NotNull
  private static HandMadeMarket convoyMarket() {
    return new HandMadeMarket()
        .terminal(1, 11, LoadingMode.AUTO_LOAD)
        .terminal(2, 12, LoadingMode.AUTO_LOAD)
        .terminal(3, 13, LoadingMode.AUTO_LOAD)
        .sells(1, 100, 10_000, 20)
        .buys(2, 100, 11_000, 20)
        .buys(3, 100, 20_000, 20);
  }

  @NotNull
  private static List<RoutePlan> optimiseConvoy(@NotNull HandMadeMarket market) {
    List<RouteShip> ships =
        List.of(RouteInstances.ship(10, 200_000L), RouteInstances.ship(10, 1_000L));
    RouteQuery query = RouteInstances.query(ships, 3, false, RouteObjective.FASTEST);
    SearchEffort twoCandidates =
        new SearchEffort(2, 2, EFFORT.width(), EFFORT.climbs(), EFFORT.pairs());

    return new RouteSearch(
            query, market.snapshot(), HandMadeMarket.legs(), twoCandidates, () -> false)
        .startingFrom(List.of(id(1), id(2), id(3)))
        .run(_ -> {})
        .routes();
  }

  @Test
  void fastestKeepsTheOnlyPayableRouteAfterDroppingAnIdleStopFromTheGivenRoute() {
    List<RoutePlan> found = optimiseConvoy(convoyMarket());

    assertThat(found)
        .singleElement()
        .satisfies(route -> {
          assertThat(stops(route)).containsExactly(id(1), id(3));
          assertThat(route.profit()).isEqualTo(10_000_000);
        });
  }

  @Test
  void aDetourThatLeavesTheSamePayableRouteKeepsRoomForAnAlternative() {
    HandMadeMarket traded =
        convoyMarket().terminal(4, 14, LoadingMode.AUTO_LOAD).buys(4, 100, 19_000, 20);

    List<RoutePlan> found = optimiseConvoy(traded);

    assertThat(found)
        .extracting(RouteSearchTest::stops)
        .containsExactly(List.of(id(1), id(3)), List.of(id(1), id(4)));
  }

  @NotNull
  private static List<RoutePlan> hourlyConvoy(@NotNull HandMadeMarket market, int stops) {
    RouteShip ship = RouteInstances.ship(10, 6_000L);
    RouteQuery query =
        RouteInstances.query(List.of(ship, ship), stops, false, RouteObjective.PROFIT_PER_HOUR);
    return new RouteSearch(
            query, market.snapshot(), HandMadeMarket.legs(), SearchEffort.THOROUGH, () -> false)
        .run(_ -> {})
        .routes();
  }

  @Test
  void theOnlyAffordablePairSurvivesMoreProfitableTradesThatNoShipCanPayFor() {
    HandMadeMarket trades = new HandMadeMarket();
    int sellers = 7;
    int affordableBuyer = 2 * sellers + 1;
    for (int seller = 1; seller <= sellers; seller++) {
      int buyer = seller + sellers;
      trades.terminal(seller, seller, LoadingMode.AUTO_LOAD).sells(seller, 100, 10_000, 1);
      trades.terminal(buyer, buyer, LoadingMode.AUTO_LOAD).buys(buyer, 100, 30_000, 1);
    }
    trades
        .sells(1, 200, 5_000, 1)
        .terminal(affordableBuyer, affordableBuyer, LoadingMode.AUTO_LOAD)
        .buys(affordableBuyer, 200, 7_000, 1);

    assertThat(hourlyConvoy(trades, 2))
        .singleElement()
        .satisfies(route -> {
          assertThat(stops(route)).containsExactly(id(1), id(affordableBuyer));
          assertThat(route.profit()).isEqualTo(200_000);
        });
  }

  @Test
  void idleDetoursAroundAnUnaffordableTradeLeaveRoomForTwoSuccessiveTrades() {
    HandMadeMarket trades = new HandMadeMarket();
    for (int stop = 1; stop <= 10; stop++) {
      trades.terminal(stop, stop, LoadingMode.AUTO_LOAD);
    }
    trades.sells(1, 100, 10_000, 20);
    for (int buyer = 2; buyer <= 4; buyer++) {
      trades.buys(buyer, 100, 20_000, 20);
    }
    trades.sells(5, 200, 500, 20).buys(6, 200, 600, 20).sells(6, 300, 500, 20);
    for (int buyer = 7; buyer <= 10; buyer++) {
      trades.buys(buyer, 300, 600, 20);
    }

    assertThat(hourlyConvoy(trades, 3))
        .first()
        .satisfies(route -> {
          assertThat(stops(route)).startsWith(id(5), id(6)).hasSize(3);
          assertThat(route.profit()).isEqualTo(400_000);
        });
  }

  @Test
  void tradesNoShipCanStartDoNotFillTheHourlyFinalists() {
    HandMadeMarket market = new HandMadeMarket();
    for (int stop = 1; stop <= 15; stop++) {
      market.terminal(stop, stop, LoadingMode.AUTO_LOAD);
    }
    for (int seller = 1; seller <= 4; seller++) {
      market
          .sells(seller, 100, 10_000, 1)
          .buys(seller + 4, 100, 30_000, 1)
          .sells(seller + 4, 200, 10_000, 1)
          .buys(seller + 8, 200, 30_000, 1);
    }
    market
        .sells(13, 300, 500, 20)
        .buys(14, 300, 600, 20)
        .sells(14, 400, 500, 20)
        .buys(15, 400, 600, 20);

    RoutePlan best = hourlyConvoy(market, 3).getFirst();
    assertThat(stops(best)).containsExactly(id(13), id(14), id(15));
    assertThat(best.profit()).isEqualTo(400_000);
  }

  @ParameterizedTest(name = "{5}, sell at {0}, buy at {1}, finish at {2}, saved pair {4}")
  @CsvSource({
    "1000, 10000, 50000, 8800000, false, MAX_PROFIT",
    "1300, 13000, 50000, 8800000, false, MAX_PROFIT",
    "1300, 13000, 50000, 8800000, true, MAX_PROFIT",
    "1000, 10000, 15000, 1800000, false, MAX_PROFIT",
    "1000, 10000, 50000, 8800000, false, PROFIT_PER_HOUR"
  })
  void anEarlierSaleCanFundTheBestPairEvenWhenNeitherShipCanPayForItAtTheStart(
      int sale,
      int purchase,
      int lastSale,
      long profit,
      boolean savedPair,
      RouteObjective objective) {
    HandMadeMarket market = new HandMadeMarket();
    for (int stop = 1; stop <= 17; stop++) {
      market.terminal(stop, stop, LoadingMode.AUTO_LOAD);
    }
    market.sells(1, 100, 600, 20).buys(2, 100, sale, 20);
    market.sells(2, 200, purchase, 20).buys(3, 200, lastSale, 20);
    for (int seller = 4; seller <= 10; seller++) {
      market.sells(seller, 300, 600, 20).buys(seller + 7, 300, sale + 100, 20);
    }
    RouteShip ship = RouteInstances.ship(10, 6_000L);
    RouteQuery query = RouteInstances.query(List.of(ship, ship), 3, false, objective);

    RouteSearch search =
        new RouteSearch(
            query, market.snapshot(), HandMadeMarket.legs(), SearchEffort.THOROUGH, () -> false);
    if (savedPair) {
      search.startingFrom(List.of(id(2), id(3)));
    }

    assertThat(search.run(_ -> {}).routes())
        .first()
        .satisfies(route -> {
          assertThat(stops(route)).containsExactly(id(1), id(2), id(3));
          assertThat(route.profit()).isEqualTo(profit);
        });
  }

  @Test
  void stoppingBeforeTheFinalRoundKeepsAnImprovementAlreadyPlannedByShip() {
    RouteShip ship = RouteInstances.ship(400, 300_000L);
    RouteQuery query =
        RouteInstances.query(List.of(ship, ship), 3, false, RouteObjective.MAX_PROFIT);
    AtomicInteger asked = new AtomicInteger();
    SearchResult full = stoppedAfter(Integer.MAX_VALUE, query, asked);
    int beforeTheFinalists = asked.getAndSet(0) - EFFORT.finalists();

    SearchResult cut = stoppedAfter(beforeTheFinalists, query, asked);

    assertThat(cut.complete()).isFalse();
    assertThat(cut.routes().getFirst()).isEqualTo(full.routes().getFirst());
  }

  @Test
  void aGivenRouteTheRequestForbidsDoesNotCount() {
    List<UUID> stops = stops(routes(free).getFirst());
    RouteQuery excluding = free.withExcludedTerminalIds(Set.of(stops.getFirst()));

    assertThat(
            new RouteSearch(excluding, market.snapshot(), market.legs(), EFFORT, () -> false)
                .startingFrom(stops)
                .run(_ -> {})
                .routes())
        .isEqualTo(routes(excluding));
  }

  @Test
  void aStopNobodyNamedAlwaysTrades() {
    assertThat(routes(free))
        .allSatisfy(
            plan -> assertThat(plan.stops()).allSatisfy(s -> assertThat(s.trades()).isNotEmpty()));
  }

  @Test
  void noLegLeadsWhereNothingIsOpen() {
    Set<UUID> cutOff = Set.copyOf(market.terminalIds().subList(0, 7));
    LegTimes legs =
        (from, to) ->
            cutOff.contains(from) == cutOff.contains(to)
                ? market.legs().seconds(from, to)
                : LegTimes.UNREACHABLE;

    List<RoutePlan> found = routes(free, market.snapshot(), legs);

    assertThat(found)
        .isNotEmpty()
        .allSatisfy(plan ->
            assertThat(Collections.disjoint(stops(plan), cutOff) || cutOff.containsAll(stops(plan)))
                .isTrue());
  }

  @Test
  void anUnknownDurationIsShownOnlyWhereNoTimeCounts() {
    LegTimes unknown = (_, _) -> LegTimes.UNKNOWN;

    assertThat(routes(free, market.snapshot(), unknown))
        .isNotEmpty()
        .allSatisfy(plan -> assertThat(plan.seconds()).isEmpty());
    assertThat(routes(RouteInstances.within(free, Duration.ofHours(9)), market.snapshot(), unknown))
        .isEmpty();
    for (RouteObjective timed : List.of(RouteObjective.PROFIT_PER_HOUR, RouteObjective.FASTEST)) {
      RouteQuery query = RouteInstances.query(free.ships(), 5, false, timed);
      assertThat(routes(query, market.snapshot(), unknown)).isEmpty();
    }
  }

  @Test
  void aTimeLimitHoldsAndLeavesCargoBehindForIt() {
    Duration limit = Duration.ofMinutes(35);

    List<RoutePlan> found = routes(RouteInstances.within(free, limit));

    assertThat(found)
        .isNotEmpty()
        .allSatisfy(plan ->
            assertThat(plan.seconds().orElseThrow()).isLessThanOrEqualTo(limit.toSeconds()));
    assertThat(found.getFirst().profit()).isLessThan(routes(free).getFirst().profit());
  }

  @Test
  void fastestEarnsTheMinimumOnEveryRoute() {
    RouteQuery fastest = RouteInstances.query(free.ships(), 5, false, RouteObjective.FASTEST);

    assertThat(routes(fastest))
        .isNotEmpty()
        .allSatisfy(plan -> assertThat(plan.profit()).isGreaterThanOrEqualTo(5_000_000));
  }

  @ParameterizedTest
  @EnumSource
  void noShipSpendsMoreThanItHasByThen(RouteObjective objective) {
    SplittableRandom random = new SplittableRandom(61);
    for (int i = 0; i < 40; i++) {
      List<RouteShip> ships =
          Stream.generate(() -> RouteInstances.ship(random, true)).limit(1 + i % 3).toList();
      RouteInstances.Market traded = RouteInstances.market(i, 10, 12);
      RouteQuery query = RouteInstances.query(ships, 4, i % 2 == 0, objective);

      for (RoutePlan plan : routes(query, traded.snapshot(), traded.legs())) {
        for (int ship = 0; ship < ships.size(); ship++) {
          assertThat(leastCash(plan, ship, ships.get(ship).startingCapital() * 100))
              .as("market %d, ship %d", i, ship)
              .isNotNegative();
        }
      }
    }
  }

  private static long leastCash(RoutePlan plan, int ship, long capital) {
    long cash = capital;
    long least = capital;
    for (PlannedStop stop : plan.stops()) {
      for (TradeLine trade : stop.trades()) {
        long amount = trade.scuPerShip().get(ship) * trade.offer().price();
        cash += trade.offer().side() == TradeSide.SALE ? amount : -amount;
      }
      least = Math.min(least, cash);
    }
    return least;
  }

  @Test
  void aStoppedSearchReturnsWhatItHasAndSaysSo() {
    AtomicInteger asked = new AtomicInteger();

    SearchResult cut = stoppedAfter(300, free, asked);

    assertThat(cut.complete()).isFalse();
    assertThat(cut.routes()).isNotEmpty();
    assertThat(asked.get()).isLessThan(400);
  }

  @Test
  void aConvoyToldToStopPlansItsShipsOnlyUntilThereIsARoute() {
    RouteShip ship = RouteInstances.ship(400, 300_000L);
    RouteQuery query =
        RouteInstances.query(List.of(ship, ship), 2, false, RouteObjective.MAX_PROFIT);
    AtomicInteger asked = new AtomicInteger();
    stoppedAfter(Integer.MAX_VALUE, query, asked);
    int beforeTheFinalists = asked.getAndSet(0) - EFFORT.finalists();

    SearchResult cut = stoppedAfter(beforeTheFinalists, query, asked);

    assertThat(cut.complete()).isFalse();
    assertThat(cut.routes()).hasSize(1);

    asked.set(0);
    SearchResult comparison =
        new RouteSearch(
                query,
                market.snapshot(),
                market.legs(),
                EFFORT,
                () -> asked.incrementAndGet() > beforeTheFinalists)
            .runComparison();

    assertThat(comparison.complete()).isFalse();
    assertThat(comparison.routes()).isEmpty();
  }

  private SearchResult stoppedAfter(int questions, RouteQuery query, AtomicInteger asked) {
    return new RouteSearch(
            query,
            market.snapshot(),
            market.legs(),
            EFFORT,
            () -> asked.incrementAndGet() > questions)
        .run(_ -> {});
  }

  @Test
  void aMarketWithoutTradeHasNoRoute() {
    RouteSnapshot empty =
        new RouteSnapshot(
            Set.of(),
            Map.<UUID, RouteTerminal>of(),
            Set.of(),
            Map.of(),
            market.snapshot().loading(),
            List.of(),
            RouteRatings.NONE);

    SearchResult result =
        new RouteSearch(free, empty, market.legs(), EFFORT, () -> false).run(_ -> {});

    assertThat(result.routes()).isEmpty();
    assertThat(result.complete()).isTrue();
  }

  private List<RoutePlan> routes(RouteQuery query) {
    return routes(query, market.snapshot(), market.legs());
  }

  private static List<RoutePlan> routes(RouteQuery query, RouteSnapshot snapshot, LegTimes legs) {
    SearchResult result = new RouteSearch(query, snapshot, legs, EFFORT, () -> false).run(_ -> {});
    assertThat(result.complete()).isTrue();
    return result.routes();
  }

  private static List<UUID> stops(RoutePlan plan) {
    return plan.stops().stream().map(PlannedStop::terminalId).toList();
  }
}
