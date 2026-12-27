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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.BoxRate;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Routes worked out by hand: their times, their cargo and what is said about them (REQ-TRADE-009,
 * REQ-TRADE-014, REQ-TRADE-034 to REQ-TRADE-038). A stop has five minutes of overhead and a further
 * loading ship adds one.
 */
class RoutePlanTest {

  private static final int ORE = 100;
  private static final int WASTE = 101;
  private static final int GAS = 101;
  private static final int OVERHEAD = 300;
  private static final int SURCHARGE = 60;
  private static final int LEG = HandMadeMarket.LEG;
  private static final LoadingMode AUTO = LoadingMode.AUTO_LOAD;
  private static final LoadingMode DOCK = LoadingMode.LOADING_DOCK;

  @Test
  void theDurationIsTheSumOfItsParts() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, AUTO)
            .terminal(2, 12, AUTO)
            .sells(1, ORE, 100, 50)
            .buys(2, ORE, 200, 50);

    RoutePlan plan = best(market, RouteObjective.MAX_PROFIT, 2, false, ship(20));

    assertThat(plan.profit()).isEqualTo(20 * 100 * 100);
    assertThat(plan.stops()).extracting(PlannedStop::loadingSeconds).containsExactly(120.0, 120.0);
    assertThat(plan.seconds()).hasValue(2 * OVERHEAD + LEG + 2 * 120);
  }

  @Test
  void whatTheTerminalAsksForLoadingIsShownAndNotTakenFromTheProfit() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, AUTO)
            .terminal(2, 12, AUTO)
            .sells(1, ORE, 100, 50)
            .buys(2, ORE, 200, 50);
    long fee = 5_000 + 20 * 7;
    market.asks(new BoxRate(5_000, Map.of(1, 7.0)));

    RoutePlan plan = best(market, RouteObjective.MAX_PROFIT, 2, false, ship(20));

    assertThat(plan.stops()).extracting(PlannedStop::autoLoadFee).containsExactly(fee, fee);
    assertThat(plan.profit()).isEqualTo(20 * 100 * 100);
  }

  @Test
  void aStopThatUnloadsAndLoadsDoesOneAfterTheOther() {
    RoutePlan plan = best(chain(12), RouteObjective.MAX_PROFIT, 3, false, ship(20));

    PlannedStop middle = plan.stops().get(1);
    assertThat(middle.trades())
        .extracting(line -> line.offer().side(), line -> line.scu())
        .containsExactly(tuple(TradeSide.SALE, 20), tuple(TradeSide.PURCHASE, 20));
    assertThat(middle.loadingSeconds()).isEqualTo(240);
    assertThat(middle.loadingModes()).containsExactly(AUTO);
    assertThat(plan.seconds()).hasValue(3 * OVERHEAD + 2 * LEG + 4 * 120);
  }

  @Test
  void twoTerminalsOfOnePlaceInARowHaveOneOverhead() {
    RoutePlan plan = best(chain(11), RouteObjective.MAX_PROFIT, 3, false, ship(20));

    assertThat(plan.stops())
        .extracting(PlannedStop::overheadSeconds)
        .containsExactly(300.0, 0.0, 300.0);
    assertThat(plan.seconds()).hasValue(2 * OVERHEAD + 2 * LEG + 4 * 120);
  }

  @Test
  void aReturnTakesItsUnloadingAlone() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, AUTO)
            .terminal(2, 12, AUTO)
            .sells(1, ORE, 100, 50)
            .buys(2, ORE, 200, 50)
            .sells(2, GAS, 100, 50)
            .buys(1, GAS, 150, 50);

    RoutePlan plan = best(market, RouteObjective.MAX_PROFIT, 2, true, ship(20));

    assertThat(plan.stops())
        .extracting(PlannedStop::terminalId)
        .containsExactly(id(1), id(2), id(1));
    assertThat(plan.profit()).isEqualTo(20 * 150 * 100);
    assertThat(plan.seconds()).hasValue(2 * OVERHEAD + 2 * LEG + 4 * 120);
  }

  @Test
  void cargoNotWorthItsLoadingStaysBehindPerHourButNotForMaximumProfit() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, AUTO)
            .terminal(2, 12, AUTO)
            .sells(1, ORE, 100, 50)
            .buys(2, ORE, 1_100, 50)
            .sells(1, GAS, 100, 500)
            .buys(2, GAS, 101, 500);

    RoutePlan full = best(market, RouteObjective.MAX_PROFIT, 2, false, ship(500));
    RoutePlan quick = best(market, RouteObjective.PROFIT_PER_HOUR, 2, false, ship(500));

    assertThat(full.profit()).isEqualTo((50 * 1_000 + 450) * 100);
    assertThat(quick.profit()).isEqualTo(50 * 1_000 * 100);
    assertThat(quick.stops().getFirst().trades()).hasSize(1);
  }

  @Test
  void aSaleWithoutReportedDemandSaysSoAndNeverRunsOut() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, DOCK)
            .terminal(2, 12, DOCK)
            .sells(1, ORE, 100, 70)
            .buys(2, ORE, 200, null);

    RoutePlan plan = best(market, RouteObjective.MAX_PROFIT, 2, false, ship(20));

    TradeLine sale = plan.stops().getLast().trades().getFirst();
    assertThat(sale.scu()).isEqualTo(20);
    assertThat(sale.offer().scu()).isNull();
    assertThat(plan.runsCovered()).isEqualTo(OptionalInt.of(3));
  }

  @Test
  void plannedRunsLeaveEnoughForEachOfThem() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, DOCK)
            .terminal(2, 12, DOCK)
            .sells(1, ORE, 100, 50)
            .buys(2, ORE, 200, 40);

    RoutePlan plan = first(market, query(RouteObjective.MAX_PROFIT, 2, false, 3, ship(100)));

    assertThat(plan.stops().getFirst().trades().getFirst().scu()).isEqualTo(13);
    assertThat(plan.runsCovered()).isEqualTo(OptionalInt.of(3));
  }

  @Test
  void aConvoyWaitsForItsSlowestShipAndAddsASurchargeForEachFurtherOne() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, AUTO)
            .terminal(2, 12, AUTO)
            .sells(1, ORE, 100, 1_000)
            .buys(2, ORE, 200, 1_000);

    RoutePlan plan =
        best(market, RouteObjective.MAX_PROFIT, 2, false, ship(20), ship(80), ship(50));

    PlannedStop start = plan.stops().getFirst();
    assertThat(start.trades().getFirst().scuPerShip()).containsExactly(20, 80, 50);
    assertThat(start.loadingSeconds()).isEqualTo(180);
    assertThat(start.surchargeSeconds()).isEqualTo(2 * SURCHARGE);
    assertThat(plan.seconds()).hasValue(2 * OVERHEAD + LEG + 2 * (180 + 2 * SURCHARGE));
    assertThat(plan.ships())
        .extracting(ShipResult::capital)
        .containsExactly(2_000L * 100, 8_000L * 100, 5_000L * 100);
  }

  @Test
  void aConvoyPaysItsSurchargeOncePerVisitToAPlace() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, AUTO)
            .terminal(2, 11, AUTO)
            .terminal(3, 12, AUTO)
            .sells(1, ORE, 100, 50)
            .sells(2, WASTE, 100, 50)
            .buys(3, ORE, 200, 50)
            .buys(3, WASTE, 200, 50);

    RoutePlan plan = best(market, RouteObjective.MAX_PROFIT, 3, false, ship(50), ship(50));

    assertThat(plan.stops())
        .extracting(PlannedStop::surchargeSeconds)
        .containsExactly((double) SURCHARGE, 0.0, (double) SURCHARGE);
  }

  @Test
  void anotherTerminalOfThePlaceDoesNotSaveTheSurcharge() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, AUTO)
            .terminal(2, 12, AUTO)
            .terminal(3, 11, AUTO)
            .sells(1, ORE, 100, 100)
            .buys(2, ORE, 200, 100);
    RouteQuery through =
        RouteInstances.through(
            query(RouteObjective.MAX_PROFIT, 3, false, 1, ship(50), ship(50)),
            HandMadeMarket.id(3),
            null,
            Set.of());

    PlannedStop second = first(market, through).stops().get(1);

    assertThat(second.terminalId()).isEqualTo(HandMadeMarket.id(1));
    assertThat(second.surchargeSeconds()).isEqualTo(SURCHARGE);
  }

  @Test
  void oneShipOfAConvoyNeverPaysForAnother() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, AUTO)
            .terminal(2, 12, AUTO)
            .sells(1, ORE, 100, 1_000)
            .buys(2, ORE, 200, 1_000);

    RoutePlan plan =
        best(market, RouteObjective.MAX_PROFIT, 2, false, ship(50, 1_000L), ship(50, 100_000L));

    assertThat(plan.stops().getFirst().trades().getFirst().scuPerShip()).containsExactly(10, 50);
    assertThat(plan.ships())
        .extracting(ship -> ship.expected().profit())
        .containsExactly(100_000L, 500_000L);
  }

  @Test
  void withASafetyMarginTheCashPaysTheDearerPriceAndBothResultsAreTold() {
    RoutePlan plan =
        best(
            pair(10_000, 11_000).safetyMargin(4),
            RouteObjective.MAX_PROFIT,
            2,
            false,
            ship(200, 1_000_000L));

    assertThat(plan.lots())
        .containsExactly(new RouteLot(id(ORE), 0, 1, List.of(96), 1_000_000, 1_100_000));
    assertThat(plan.ships())
        .containsExactly(
            new ShipResult(
                96L * 1_040_000,
                new ShipResult.Earnings(96L * 1_056_000, 96L * 16_000),
                new ShipResult.Earnings(96L * 1_100_000, 96L * 100_000)));
    assertThat(plan.profit()).isEqualTo(96L * 16_000);
    assertThat(plan.expectedProfit()).isEqualTo(96L * 100_000);
  }

  @Test
  void aTradeThatEarnsNothingWithTheSafetyMarginIsNoRoute() {
    HandMadeMarket market = pair(10_000, 11_000);
    RouteQuery query = query(RouteObjective.MAX_PROFIT, 2, false, 1, ship(20));

    assertThat(search(market.safetyMargin(4), query).routes()).isNotEmpty();
    assertThat(search(market.safetyMargin(5), query).routes()).isEmpty();
  }

  @Test
  void theSafetyMarginDecidesWhichRouteIsBest() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, DOCK)
            .terminal(2, 12, DOCK)
            .terminal(3, 13, DOCK)
            .sells(1, ORE, 100, 50)
            .buys(2, ORE, 200, 50)
            .sells(1, GAS, 2_000, 50)
            .buys(3, GAS, 2_110, 50);

    assertThat(best(market, RouteObjective.MAX_PROFIT, 2, false, ship(20)).stops().getLast())
        .returns(id(3), PlannedStop::terminalId);
    assertThat(
            best(market.safetyMargin(1), RouteObjective.MAX_PROFIT, 2, false, ship(20))
                .stops()
                .getLast())
        .returns(id(2), PlannedStop::terminalId);
  }

  private static HandMadeMarket pair(long purchasePrice, long salePrice) {
    return new HandMadeMarket()
        .terminal(1, 11, DOCK)
        .terminal(2, 12, DOCK)
        .sells(1, ORE, purchasePrice, 500)
        .buys(2, ORE, salePrice, 500);
  }

  @Test
  void amongEqualRoutesTheOneWithTheFresherOldestPriceWins() {
    Instant old = Instant.parse("2954-06-01T00:00:00Z");
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, DOCK)
            .terminal(2, 12, DOCK)
            .terminal(3, 13, DOCK)
            .offer(1, ORE, TradeSide.PURCHASE, 100, 50, true, old.plusSeconds(500))
            .offer(2, ORE, TradeSide.SALE, 200, 50, true, old)
            .offer(3, ORE, TradeSide.SALE, 200, 50, true, old.plusSeconds(100));

    SearchResult result = search(market, query(RouteObjective.MAX_PROFIT, 2, false, 1, ship(20)));

    assertThat(result.routes())
        .extracting(plan -> plan.stops().getLast().terminalId())
        .containsExactly(id(3), id(2));
    assertThat(result.routes())
        .extracting(RoutePlan::oldestPrice)
        .containsExactly(old.plusSeconds(100), old);
  }

  @Test
  void amongEqualRoutesTheShorterThenTheCheaperOneWins() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, DOCK)
            .terminal(2, 11, DOCK)
            .terminal(3, 13, DOCK)
            .terminal(4, 14, DOCK)
            .sells(1, ORE, 100, 50)
            .buys(2, ORE, 200, 50)
            .buys(3, ORE, 200, 50)
            .sells(4, GAS, 50, 50)
            .buys(3, GAS, 150, 50);

    SearchResult result = search(market, query(RouteObjective.MAX_PROFIT, 2, false, 1, ship(20)));

    assertThat(result.routes())
        .extracting(plan -> plan.stops().stream().map(PlannedStop::terminalId).toList())
        .containsExactly(List.of(id(1), id(2)), List.of(id(4), id(3)), List.of(id(1), id(3)));
  }

  @Test
  void aStopNoShipCanPayForOnItsOwnIsLeftOut() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, DOCK)
            .terminal(2, 12, DOCK)
            .terminal(3, 13, DOCK)
            .sells(1, ORE, 100, 5)
            .buys(2, ORE, 200, 5)
            .sells(2, GAS, 2_400, 1)
            .buys(3, GAS, 9_000, 1);
    RouteQuery query =
        query(RouteObjective.MAX_PROFIT, 3, false, 1, ship(50, 1_000), ship(50, 1_000));

    assertThat(search(market, query).routes())
        .isNotEmpty()
        .allSatisfy(plan ->
            assertThat(plan.stops()).allSatisfy(stop -> assertThat(stop.trades()).isNotEmpty()));
  }

  @Test
  void onlyProbablyAvailableRowsCountWhenAskedFor() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, DOCK)
            .terminal(2, 12, DOCK)
            .offer(1, ORE, TradeSide.PURCHASE, 100, 50, false, Instant.EPOCH)
            .buys(2, ORE, 900, 50)
            .sells(1, GAS, 100, 50)
            .buys(2, GAS, 110, 50);
    RouteQuery any = query(RouteObjective.MAX_PROFIT, 2, false, 1, ship(20));
    RouteQuery likely =
        new RouteQuery(
            any.ships(),
            any.maxStops(),
            any.roundTrip(),
            null,
            null,
            any.objective(),
            null,
            null,
            any.places(),
            any.forcedTerminalIds(),
            any.excludedTerminalIds(),
            Map.of(),
            any.commodities(),
            new RouteOfferFilters(true, null, null, null),
            any.overheads(),
            any.plannedRuns());

    assertThat(first(market, any).profit()).isEqualTo(20 * 800 * 100);
    assertThat(first(market, likely).profit()).isEqualTo(20 * 10 * 100);
  }

  /** Ore from the first terminal to the second, gas from the second to the third. */
  private static HandMadeMarket chain(int placeOfTheSecond) {
    return new HandMadeMarket()
        .terminal(1, 11, AUTO)
        .terminal(2, placeOfTheSecond, AUTO)
        .terminal(3, 13, AUTO)
        .sells(1, ORE, 100, 50)
        .buys(2, ORE, 200, 50)
        .sells(2, GAS, 100, 50)
        .buys(3, GAS, 200, 50);
  }

  private static RoutePlan best(
      HandMadeMarket market,
      RouteObjective objective,
      int maxStops,
      boolean roundTrip,
      RouteShip... ships) {
    return first(market, query(objective, maxStops, roundTrip, 1, ships));
  }

  private static RoutePlan first(HandMadeMarket market, RouteQuery query) {
    return search(market, query).routes().getFirst();
  }

  private static SearchResult search(HandMadeMarket market, RouteQuery query) {
    return new RouteSearch(
            query,
            market.snapshot(),
            HandMadeMarket.legs(),
            new SearchEffort(5, 5, 8, 2, 8),
            () -> false)
        .run(_ -> {});
  }

  private static RouteQuery query(
      RouteObjective objective, int maxStops, boolean roundTrip, int runs, RouteShip... ships) {
    RouteQuery query = RouteInstances.query(List.of(ships), maxStops, roundTrip, objective);
    return new RouteQuery(
        query.ships(),
        maxStops,
        roundTrip,
        null,
        null,
        objective,
        null,
        query.minimumProfit(),
        query.places(),
        query.forcedTerminalIds(),
        query.excludedTerminalIds(),
        Map.of(),
        query.commodities(),
        query.offers(),
        query.overheads(),
        runs);
  }

  private static UUID id(int number) {
    return HandMadeMarket.id(number);
  }

  private static RouteShip ship(int hold) {
    return RouteInstances.ship(hold, null);
  }

  private static RouteShip ship(int hold, long capital) {
    return RouteInstances.ship(hold, capital);
  }
}
