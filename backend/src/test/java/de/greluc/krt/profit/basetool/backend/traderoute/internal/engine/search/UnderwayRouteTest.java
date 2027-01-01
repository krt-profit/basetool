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
import static de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RouteInstances.ship;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.Underway;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The rest of a route whose ships have cargo aboard (REQ-TRADE-044, block 5). */
class UnderwayRouteTest {

  private static final int ORE = 100;
  private static final int GAS = 101;
  private static final int FUEL = 102;
  private static final int LEG = HandMadeMarket.LEG;

  @Test
  void cargoAboardIsSoldWhereItEarnsMostAndTheFreeHoldIsFilled() {
    HandMadeMarket market =
        stops()
            .sells(1, GAS, 50, 500)
            .buys(2, ORE, 150, 500)
            .buys(3, ORE, 300, 20)
            .buys(3, GAS, 90, 500);

    RoutePlan plan = editor(market, query(ship(40, null)), aboard(ORE, 30, 100), 1, 2, 3).replan();

    assertThat(plan.lots())
        .containsExactlyInAnyOrder(
            lot(ORE, 0, 2, 10, 100, 150), lot(ORE, 0, 3, 20, 100, 300), lot(GAS, 1, 3, 10, 50, 90));
    assertThat(plan.profit()).isEqualTo((10 * 50 + 20 * 200 + 10 * 40) * 100);
  }

  @Test
  void cargoAboardKeepsWhatItCostWhateverTheSafetyMargin() {
    HandMadeMarket market = stops().buys(2, ORE, 150, 500).safetyMargin(10);

    RoutePlan plan = editor(market, query(ship(40, null)), aboard(ORE, 30, 100), 1, 2).replan();

    assertThat(plan.lots()).containsExactly(lot(ORE, 0, 2, 30, 100, 150));
    assertThat(plan.profit()).isEqualTo(30 * (135 - 100) * 100);
    assertThat(plan.expectedProfit()).isEqualTo(30 * (150 - 100) * 100);
  }

  @Test
  void theLandingOfTheCargoAboardTakesNoTimeAndTradesNothing() {
    HandMadeMarket market = stops().buys(2, ORE, 150, 500);

    RoutePlan plan = editor(market, query(ship(40, null)), aboard(ORE, 30, 100), 1, 2).replan();

    PlannedStop first = plan.stops().getFirst();
    assertThat(first.trades()).isEmpty();
    assertThat(first.overheadSeconds() + first.surchargeSeconds() + first.loadingSeconds())
        .isZero();
    assertThat(plan.legSeconds()).containsExactly(0.0, (double) LEG);
    assertThat(plan.runsCovered()).hasValue(500 / 30);
  }

  @Test
  void cargoNobodyBuysStaysAboardAndTakesItsRoom() {
    HandMadeMarket market =
        stops().sells(1, GAS, 50, 500).buys(2, ORE, 150, 10).buys(2, GAS, 90, 500);

    RoutePlan plan = editor(market, query(ship(40, null)), aboard(ORE, 30, 100), 1, 2).replan();

    assertThat(plan.lots())
        .containsExactlyInAnyOrder(lot(ORE, 0, 2, 10, 100, 150), lot(GAS, 1, 2, 10, 50, 90));
  }

  @Test
  void aLowerLimitRequiresSellingAtTheFirstLandingEvenWhenTheNextPaysMore() {
    var market = stops().buys(1, ORE, 150, 1).buys(2, ORE, 300, 1).buys(2, GAS, 200, 1);
    var request = query(ship(4, null));
    var limited = request.withCommodities(request.commodities().withMaxDistinctCommodities(1));
    var aboard = oreAndGas(List.of(1));

    var editor = editor(market, limited, aboard, 1, 2);
    assertThat(editor.replan().lots())
        .containsExactlyInAnyOrder(lot(ORE, 0, 1, 1, 100, 150), lot(GAS, 0, 2, 1, 100, 200));
    assertThat(editor.keep(List.of()).lots())
        .containsExactlyInAnyOrder(lot(ORE, 0, 1, 1, 100, 150), lot(GAS, 0, 2, 1, 100, 200));
    assertThat(editor(market, request, aboard, 1, 2).replan().lots())
        .containsExactlyInAnyOrder(lot(ORE, 0, 2, 1, 100, 300), lot(GAS, 0, 2, 1, 100, 200));
  }

  @Test
  void keepingValidSalesOfCargoAboardCannotAddAnotherKindAboveTheNewLimit() {
    var market =
        stops()
            .buys(1, ORE, 150, 1)
            .sells(1, FUEL, 10, 2)
            .buys(2, ORE, 300, 1)
            .buys(2, GAS, 200, 1)
            .buys(2, FUEL, 400, 2);
    var request = query(ship(4, null));
    var limited = request.withCommodities(request.commodities().withMaxDistinctCommodities(1));
    var editor = editor(market, limited, oreAndGas(List.of(1)), 1, 2);
    var wanted = List.of(wanted(ORE, 0, 2, 1), wanted(GAS, 0, 2, 1), wanted(FUEL, 1, 2, 2));
    assertThat(editor.keep(wanted).lots())
        .containsExactlyInAnyOrder(lot(ORE, 0, 2, 1, 100, 300), lot(GAS, 0, 2, 1, 100, 200));
  }

  @Test
  void keepingCargoReplacesTheMissingBuyerWithoutMovingTheOtherSaleOrAddingAPurchase() {
    var market =
        stops()
            .buys(1, ORE, 150, 1)
            .sells(1, GAS, 10, 3)
            .buys(2, ORE, 300, 1)
            .buys(2, GAS, 300, 4)
            .buys(3, GAS, 200, 1);
    var request = query(ship(4, null));
    var limited = request.withCommodities(request.commodities().withMaxDistinctCommodities(1));
    var editor = editor(market, limited, oreAndGas(List.of(1)), 1, 2, 3);

    assertThat(editor.keep(List.of(wanted(ORE, 0, 3, 1), wanted(GAS, 0, 3, 1))).lots())
        .containsExactlyInAnyOrder(lot(ORE, 0, 1, 1, 100, 150), lot(GAS, 0, 3, 1, 100, 200));
  }

  @Test
  void anUnavoidableExcessBlocksAnotherCommodityUntilBothKindsCanBeSold() {
    var market =
        stops()
            .sells(1, FUEL, 1, 4)
            .buys(2, ORE, 150, 1)
            .buys(2, GAS, 200, 1)
            .sells(2, FUEL, 50, 4)
            .buys(3, FUEL, 300, 4);
    var request = query(ship(4, null));
    var limited = request.withCommodities(request.commodities().withMaxDistinctCommodities(1));

    assertThat(editor(market, limited, oreAndGas(List.of(1)), 1, 2, 3).replan().lots())
        .containsExactlyInAnyOrder(
            lot(ORE, 0, 2, 1, 100, 150), lot(GAS, 0, 2, 1, 100, 200), lot(FUEL, 2, 3, 4, 50, 300));
  }

  @Test
  void aLowerLimitCountsUntradedCargoAtTheFirstDeparture() {
    var market = stops().buys(1, ORE, 150, 1).buys(2, ORE, 300, 1);
    var request = query(ship(4, null));
    var limited = request.withCommodities(request.commodities().withMaxDistinctCommodities(1));

    assertThat(editor(market, limited, oreAndGas(List.of(1)), 1, 2).replan().lots())
        .containsExactly(lot(ORE, 0, 1, 1, 100, 150));
  }

  @Test
  void scarceDemandOnlyAllowsOneShipToReachTheNewLimitImmediately() {
    var market = stops().buys(1, ORE, 150, 1).buys(2, ORE, 300, 2).buys(2, GAS, 200, 2);
    var request = query(ship(4, null), ship(4, null));
    var limited = request.withCommodities(request.commodities().withMaxDistinctCommodities(1));
    var plan = editor(market, limited, oreAndGas(List.of(1, 1)), 1, 2).replan();

    assertThat(plan.profit()).isEqualTo((50 + 200 + 2 * 100) * 100);
    assertThat(plan.lots()).contains(new RouteLot(id(GAS), 0, 2, List.of(1, 1), 10_000, 20_000));
    assertThat(plan.lots())
        .filteredOn(lot -> lot.commodityId().equals(id(ORE)))
        .extracting(RouteLot::scuPerShip)
        .containsExactlyInAnyOrder(List.of(0, 1), List.of(1, 0));
  }

  @Test
  void scarceDemandFreesTwoSmallerHoldsWhenTheyCanCarryMoreTogether() {
    var market = stops().buys(1, ORE, 150, 2).sells(1, GAS, 50, 18).buys(2, GAS, 90, 18);
    var aboard =
        new Underway(
            null, List.of(new Underway.Cargo(id(ORE), List.of(2, 1, 1), 10_000)), List.of());
    RouteQuery request = query(ship(10, null), ship(9, null), ship(9, null));
    var limited = request.withCommodities(request.commodities().withMaxDistinctCommodities(1));
    RouteEditor editor = editor(market, limited, aboard, 1, 2);
    var planned = editor.replan().lots();
    assertThat(planned)
        .containsExactlyInAnyOrder(
            new RouteLot(id(ORE), 0, 1, List.of(0, 1, 1), 10_000, 15_000),
            new RouteLot(id(GAS), 1, 2, List.of(0, 9, 9), 5_000, 9_000));
    assertThat(editor.holdBefore(new HeldLots(1, List.of())).lots())
        .containsExactlyInAnyOrderElementsOf(planned);
  }

  @Test
  void aLimitedConvoyFreesTheLargerHoldWhenDemandIsScarce() {
    var market = stops().buys(1, ORE, 150, 1).sells(1, GAS, 50, 10).buys(2, GAS, 90, 10);
    var aboard =
        new Underway(null, List.of(new Underway.Cargo(id(ORE), List.of(1, 1), 10_000)), List.of());
    for (int first : List.of(2, 10)) {
      RouteQuery request = query(ship(first, null), ship(12 - first, null));
      var limited = request.withCommodities(request.commodities().withMaxDistinctCommodities(1));
      assertThat(editor(market, limited, aboard, 1, 2).replan().lots())
          .containsExactlyInAnyOrder(
              new RouteLot(
                  id(ORE), 0, 1, first == 10 ? List.of(1, 0) : List.of(0, 1), 10_000, 15_000),
              new RouteLot(
                  id(GAS), 1, 2, first == 10 ? List.of(10, 0) : List.of(0, 10), 5_000, 9_000));
    }
  }

  @Test
  void retainedCargoAfterTheFinalStopDoesNotCountAsAnotherDeparture() {
    var market = stops().buys(1, ORE, 150, 1).sells(1, GAS, 50, 1).buys(2, GAS, 200, 2);
    var aboard =
        new Underway(
            null,
            List.of(
                new Underway.Cargo(id(ORE), List.of(1, 1), 10_000),
                new Underway.Cargo(id(FUEL), List.of(1, 0), 10_000),
                new Underway.Cargo(id(GAS), List.of(0, 1), 10_000)),
            List.of());
    var request = query(ship(2, null), ship(2, null));
    var limited = request.withCommodities(request.commodities().withMaxDistinctCommodities(1));
    var plan = editor(market, limited, aboard, 1, 2).replan();
    assertThat(plan.profit()).isEqualTo(30_000);
    assertThat(plan.lots()).contains(new RouteLot(id(GAS), 1, 2, List.of(0, 1), 5_000, 20_000));
  }

  @Test
  void aCommodityWithoutABuyerStillOccupiesItsSlot() {
    HandMadeMarket market = stops().sells(1, GAS, 50, 500).buys(2, GAS, 90, 500);
    RouteQuery request = query(ship(40, null));
    var limited = request.withCommodities(request.commodities().withMaxDistinctCommodities(1));
    assertThat(editor(market, limited, aboard(ORE, 30, 100), 1, 2).replan().lots()).isEmpty();
  }

  @Test
  void cargoNoStopTradesLeavesTheRestOfTheHold() {
    HandMadeMarket market = stops().sells(1, GAS, 50, 500).buys(2, GAS, 90, 500);

    RoutePlan plan = editor(market, query(ship(40, null)), aboard(ORE, 30, 100), 1, 2).replan();

    assertThat(plan.lots()).containsExactly(lot(GAS, 1, 2, 10, 50, 90));
  }

  @Test
  void cargoAboardIsSoldEvenAtALoss() {
    HandMadeMarket market = stops().buys(2, ORE, 60, 500);

    RoutePlan plan = editor(market, query(ship(40, null)), aboard(ORE, 30, 100), 1, 2).replan();

    assertThat(plan.lots()).containsExactly(lot(ORE, 0, 2, 30, 100, 60));
  }

  @Test
  void aPurchaseIsPaidFromTheCashAtHandAndWhatWasSoldByThen() {
    HandMadeMarket market =
        stops().buys(1, ORE, 150, 10).sells(1, GAS, 50, 500).buys(2, GAS, 90, 500);

    RoutePlan plan = editor(market, query(ship(60, 500L)), aboard(ORE, 10, 100), 1, 2).replan();

    assertThat(plan.lots())
        .containsExactlyInAnyOrder(lot(ORE, 0, 1, 10, 100, 150), lot(GAS, 1, 2, 40, 50, 90));
  }

  @Test
  void aTradeDoneAtTheStopIsNotRepeatedByItsShipButOpenToTheOther() {
    HandMadeMarket market = stops().sells(1, GAS, 50, 60).buys(2, GAS, 90, 500);
    Underway underway =
        new Underway(null, List.of(), List.of(new Underway.Closed(id(GAS), TradeSide.PURCHASE, 0)));

    RoutePlan plan = editor(market, query(ship(40, null), ship(40, null)), underway, 1, 2).replan();

    assertThat(plan.lots())
        .containsExactly(new RouteLot(id(GAS), 1, 2, List.of(0, 40), 5_000, 9_000));
  }

  @Test
  void aShipThatSoldAtTheStopSellsTheRestLater() {
    HandMadeMarket market = stops().buys(1, ORE, 300, 500).buys(2, ORE, 150, 25);
    Underway underway =
        new Underway(
            null,
            List.of(new Underway.Cargo(id(ORE), List.of(20, 20), 10_000)),
            List.of(new Underway.Closed(id(ORE), TradeSide.SALE, 1)));

    RoutePlan plan = editor(market, query(ship(40, null), ship(40, null)), underway, 1, 2).replan();

    assertThat(plan.lots())
        .containsExactlyInAnyOrder(
            new RouteLot(id(ORE), 0, 1, List.of(20, 0), 10_000, 30_000),
            new RouteLot(id(ORE), 0, 2, List.of(0, 20), 10_000, 15_000));
  }

  @Test
  void keptCargoIsSoldWhereItWasPlannedAndElsewhereOnlyWithoutThatBuyer() {
    HandMadeMarket market = stops().buys(2, ORE, 150, 25).buys(3, ORE, 300, 500);
    List<WantedLot> wanted = List.of(wanted(ORE, 0, 2, 30));

    assertThat(
            editor(market, query(ship(40, null)), aboard(ORE, 30, 100), 1, 2, 3)
                .keep(wanted)
                .lots())
        .containsExactlyInAnyOrder(lot(ORE, 0, 2, 25, 100, 150), lot(ORE, 0, 3, 5, 100, 300));
  }

  @Test
  void keptPurchasesGainNothingNew() {
    HandMadeMarket market =
        stops().sells(1, GAS, 50, 500).buys(2, ORE, 150, 500).buys(2, GAS, 90, 500);
    List<WantedLot> wanted = List.of(wanted(ORE, 0, 2, 20), wanted(GAS, 1, 2, 5));

    assertThat(
            editor(market, query(ship(40, null)), aboard(ORE, 20, 100), 1, 2).keep(wanted).lots())
        .containsExactlyInAnyOrder(lot(ORE, 0, 2, 20, 100, 150), lot(GAS, 1, 2, 5, 50, 90));
  }

  @Test
  void aFurtherStopTakesWhatNobodyBoughtSoFar() {
    HandMadeMarket market = stops().buys(3, ORE, 150, 500);
    RouteEditor editor = editor(market, query(ship(40, null)), aboard(ORE, 30, 100), 1, 2, 3);

    assertThat(editor.holdBefore(new HeldLots(3, List.of())).lots())
        .containsExactly(lot(ORE, 0, 3, 30, 100, 150));
  }

  @Test
  void withoutALimitTheOnwardEstimateKeepsTheConvoyLoadingTime() {
    var market = stops().sells(1, GAS, 50, 10).buys(2, GAS, 90, 10);
    var aboard =
        new Underway(null, List.of(new Underway.Cargo(id(ORE), List.of(10, 0), 10_000)), List.of());
    RouteQuery request = query(ship(10, null), ship(10, null)).withUnderway(aboard);
    var unlimited = request.withCommodities(request.commodities().withMaxDistinctCommodities(0));
    var ground = RouteGround.of(unlimited, market.snapshot(), HandMadeMarket.legs());
    var order = ground.market().orderOf(List.of(Underway.ABOARD, id(1)));
    var plan = new GivenOrders(ground, () -> false).replan(order);
    var flights = new OnwardFlights(ground);
    var estimate = flights.bestFrom(plan, false).orElseThrow();
    assertThat(flights.bestFrom(plan, true)).contains(estimate);
  }

  @Test
  void everyCandidateSellsTheCargoAboardAtItsOwnPrice() {
    HandMadeMarket market = stops().buys(2, ORE, 150, 500).buys(3, ORE, 300, 500);
    RouteQuery query =
        query(ship(40, null))
            .withUnderway(aboard(ORE, 30, 100))
            .withForcedTerminalIds(Set.of(Underway.ABOARD, id(1)));
    CandidateQuestion question =
        new CandidateQuestion(
            List.of(Underway.ABOARD, id(1)), 2, new HeldLots(2, List.of()), null, false);

    assertThat(
            new CandidateSearch(
                    query,
                    market.snapshot(),
                    HandMadeMarket.legs(),
                    question,
                    Set.of(),
                    () -> false)
                .run())
        .extracting(found -> found.route().profit())
        .containsExactlyInAnyOrder(30L * 50 * 100, 30L * 200 * 100);
  }

  @Test
  void theOnwardHopStartsWithTheCashAtHandAndTheSale() {
    HandMadeMarket market =
        stops().buys(2, ORE, 150, 500).sells(2, GAS, 50, 500).buys(3, GAS, 90, 500);
    RouteQuery query =
        query(ship(100, 500L))
            .withUnderway(aboard(ORE, 10, 100))
            .withForcedTerminalIds(Set.of(Underway.ABOARD, id(1)));
    CandidateQuestion question =
        new CandidateQuestion(List.of(Underway.ABOARD, id(1)), 2, null, null, true);

    assertThat(
            new CandidateSearch(
                    query,
                    market.snapshot(),
                    HandMadeMarket.legs(),
                    question,
                    Set.of(id(2)),
                    () -> false)
                .run())
        .filteredOn(found -> found.route().stops().getLast().terminalId().equals(id(2)))
        .extracting(StopSuggestion::onward)
        .singleElement()
        .satisfies(hop -> assertThat(hop.profit()).isEqualTo(40L * 40 * 100));
  }

  @Test
  void aCommodityTheRequestExcludesIsStillSoldFromAboard() {
    HandMadeMarket market =
        stops().sells(1, ORE, 100, 500).buys(2, ORE, 150, 500).buys(2, GAS, 90, 500);
    RouteQuery query = RouteInstances.excluding(query(ship(40, null)), Set.of(id(ORE)));

    assertThat(editor(market, query, aboard(ORE, 30, 100), 1, 2).replan().lots())
        .containsExactly(lot(ORE, 0, 2, 30, 100, 150));
  }

  @Test
  void theSearchKeepsTheStartAndFindsTheBuyerOfTheCargoAboard() {
    HandMadeMarket market = stops().buys(2, ORE, 150, 500).buys(3, ORE, 300, 500);
    RouteQuery query =
        query(ship(40, null))
            .withUnderway(aboard(ORE, 30, 100))
            .withPinnedPositions(Map.of(Underway.ABOARD, 0, id(1), 1));

    List<RoutePlan> found =
        new RouteSearch(
                query,
                market.snapshot(),
                HandMadeMarket.legs(),
                new SearchEffort(5, 6, 10, 2, 8),
                () -> false)
            .run(_ -> {})
            .routes();

    assertThat(found.getFirst().stops())
        .extracting(PlannedStop::terminalId)
        .containsExactly(Underway.ABOARD, id(1), id(3));
    assertThat(found.getFirst().lots()).containsExactly(lot(ORE, 0, 2, 30, 100, 300));
  }

  @Test
  void everyPlanFitsTheHoldsTheCashAndTheMarket() {
    for (int seed = 0; seed < 150; seed++) {
      SplittableRandom random = new SplittableRandom(seed);
      RouteInstances.Market market = RouteInstances.market(seed, 12, 20);
      int ships = random.nextInt(1, 4);
      List<RouteShip> fleet =
          IntStream.range(0, ships)
              .mapToObj(_ -> RouteInstances.ship(random, random.nextBoolean()))
              .toList();
      List<UUID> stops = market.terminalIds().subList(0, random.nextInt(1, 6));
      Underway underway = aboard(random, market, fleet);
      RouteObjective objective =
          random.nextBoolean() ? RouteObjective.MAX_PROFIT : RouteObjective.PROFIT_PER_HOUR;
      RouteQuery query = RouteInstances.query(fleet, 9, false, objective);

      RouteEditor editor = editor(market, query, underway, stops);
      RoutePlan plan = editor.replan();
      assertFlyable(plan, underway, fleet, market, stops);
      List<WantedLot> wanted = plan.lots().stream().map(RouteLot::wanted).toList();
      assertThat(editor.keep(wanted).lots())
          .as("kept, seed %d", seed)
          .containsExactlyInAnyOrderElementsOf(plan.lots());
    }
  }

  private static Underway aboard(
      SplittableRandom random, RouteInstances.Market market, List<RouteShip> fleet) {
    List<UUID> commodities = market.snapshot().commodities().keySet().stream().sorted().toList();
    List<Underway.Cargo> cargo = new ArrayList<>();
    List<Underway.Closed> closed = new ArrayList<>();
    for (int kind = 0; kind < random.nextInt(4); kind++) {
      cargo.add(
          new Underway.Cargo(
              commodities.get(kind),
              fleet.stream().map(ship -> random.nextInt(ship.plannedScu() / 3 + 1)).toList(),
              random.nextLong(1_000, 1_000_000)));
      closed.add(
          new Underway.Closed(
              commodities.get(random.nextInt(commodities.size())),
              random.nextBoolean() ? TradeSide.SALE : TradeSide.PURCHASE,
              random.nextInt(fleet.size())));
    }
    return new Underway(null, cargo, closed);
  }

  /** Flies a plan ship by ship and checks the hold, the cash, the offers and the trades done. */
  private static void assertFlyable(
      RoutePlan plan,
      Underway underway,
      List<RouteShip> fleet,
      RouteInstances.Market market,
      List<UUID> stops) {
    for (int ship = 0; ship < fleet.size(); ship++) {
      int number = ship;
      int start = underway.cargo().stream().mapToInt(kind -> kind.scuPerShip().get(number)).sum();
      Long capital = fleet.get(ship).startingCapital();
      long cash = capital == null ? 0 : capital * 100;
      int hold = start;
      for (int landing = 1; landing <= stops.size(); landing++) {
        for (RouteLot lot : plan.lots()) {
          if (lot.sellStop() == landing) {
            hold -= lot.scuPerShip().get(ship);
            cash += lot.scuPerShip().get(ship) * lot.salePrice();
          }
        }
        for (RouteLot lot : plan.lots()) {
          if (lot.buyStop() == landing) {
            hold += lot.scuPerShip().get(ship);
            cash -= lot.scuPerShip().get(ship) * lot.purchasePrice();
          }
        }
        assertThat(hold).isBetween(0, Math.max(start, fleet.get(ship).plannedScu()));
        assertThat(capital == null ? 0 : cash).isNotNegative();
      }
      for (Underway.Cargo kind : underway.cargo()) {
        int sold =
            plan.lots().stream()
                .filter(lot -> lot.buyStop() == 0 && lot.commodityId().equals(kind.commodityId()))
                .mapToInt(lot -> lot.scuPerShip().get(number))
                .sum();
        assertThat(sold).isLessThanOrEqualTo(kind.scuPerShip().get(ship));
      }
    }
    for (Underway.Closed trade : underway.closed()) {
      assertThat(plan.lots())
          .filteredOn(lot ->
              lot.commodityId().equals(trade.commodityId())
                  && (trade.side() == TradeSide.SALE ? lot.sellStop() : lot.buyStop()) == 1)
          .allSatisfy(lot -> assertThat(lot.scuPerShip().get(trade.ship())).isZero());
    }
    for (int landing = 1; landing <= stops.size(); landing++) {
      for (TradeLine line : plan.stops().get(landing).trades()) {
        RouteOffer offer = line.offer();
        assertThat(line.scu()).isLessThanOrEqualTo(offer.scu() == null ? line.scu() : offer.scu());
        assertThat(market.snapshot().offers()).contains(offer);
      }
    }
  }

  private static HandMadeMarket stops() {
    return new HandMadeMarket()
        .terminal(1, 11, LoadingMode.AUTO_LOAD)
        .terminal(2, 12, LoadingMode.AUTO_LOAD)
        .terminal(3, 13, LoadingMode.AUTO_LOAD);
  }

  private static Underway aboard(int commodity, int scu, long price) {
    return new Underway(
        null, List.of(new Underway.Cargo(id(commodity), List.of(scu), price * 100)), List.of());
  }

  private static Underway oreAndGas(List<Integer> perShip) {
    return new Underway(
        null,
        List.of(
            new Underway.Cargo(id(ORE), perShip, 10_000),
            new Underway.Cargo(id(GAS), perShip, 10_000)),
        List.of());
  }

  private static RouteQuery query(RouteShip... ships) {
    return RouteInstances.query(List.of(ships), 4, false, RouteObjective.MAX_PROFIT);
  }

  private static RouteEditor editor(
      HandMadeMarket market, RouteQuery query, Underway underway, int... stops) {
    return new RouteEditor(
        query.withUnderway(underway),
        market.snapshot(),
        HandMadeMarket.legs(),
        withAboard(Arrays.stream(stops).mapToObj(HandMadeMarket::id).toList()),
        () -> false);
  }

  private static RouteEditor editor(
      RouteInstances.Market market, RouteQuery query, Underway underway, List<UUID> stops) {
    return new RouteEditor(
        query.withUnderway(underway),
        market.snapshot(),
        market.legs(),
        withAboard(stops),
        () -> false);
  }

  private static List<UUID> withAboard(List<UUID> stops) {
    return Stream.concat(Stream.of(Underway.ABOARD), stops.stream()).toList();
  }

  private static WantedLot wanted(int commodity, int buyStop, int sellStop, int scu) {
    return new WantedLot(id(commodity), buyStop, sellStop, List.of(scu));
  }

  private static RouteLot lot(
      int commodity, int buyStop, int sellStop, int scu, long purchasePrice, long salePrice) {
    return new RouteLot(
        id(commodity), buyStop, sellStop, List.of(scu), purchasePrice * 100, salePrice * 100);
  }
}
