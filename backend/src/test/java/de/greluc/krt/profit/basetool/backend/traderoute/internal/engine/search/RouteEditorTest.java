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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteTakenTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoLot;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The cargo of a stop order a member gives (REQ-TRADE-044, blocks 1 and 4). */
class RouteEditorTest {

  private static final int ORE = 100;
  private static final int GAS = 101;
  private static final int LEG = HandMadeMarket.LEG;
  private static final SearchEffort EFFORT = new SearchEffort(5, 6, 10, 2, 8);

  @ParameterizedTest(name = "{0}, {1} ships, limited cash {2}, round trip {3}")
  @CsvSource({
    "MAX_PROFIT, 1, false, false",
    "MAX_PROFIT, 3, true, true",
    "PROFIT_PER_HOUR, 1, true, false",
    "PROFIT_PER_HOUR, 2, false, true"
  })
  void theCargoPlannedAnewOnFoundStopsIsThatOfTheSearch(
      RouteObjective objective, int ships, boolean limited, boolean roundTrip) {
    for (int seed = 0; seed < 5; seed++) {
      RouteInstances.Market market = RouteInstances.market(seed, 14, 14);
      RouteQuery query = RouteInstances.query(fleet(seed, ships, limited), 4, roundTrip, objective);

      for (RoutePlan found : search(market, query)) {
        assertThat(editor(market, query, stopsOf(found, roundTrip)).replan()).isEqualTo(found);
      }
    }
  }

  @Test
  void aKeptPlanOnTheSameStopsStaysAsItIs() {
    for (int seed = 0; seed < 5; seed++) {
      RouteInstances.Market market = RouteInstances.market(seed, 14, 14);
      RouteQuery query =
          RouteInstances.query(fleet(seed, 2, true), 5, false, RouteObjective.PROFIT_PER_HOUR);

      for (RoutePlan found : search(market, query)) {
        assertThat(editor(market, query, stopsOf(found, false)).keep(wanted(found.lots())))
            .isEqualTo(found);
      }
    }
  }

  @Test
  void aRouteThatBreaksTheTimeLimitStillGetsItsBestCargo() {
    HandMadeMarket market = pair(50, 200);
    RouteQuery query =
        RouteInstances.within(
            query(RouteObjective.MAX_PROFIT, ship(20, null)), Duration.ofSeconds(LEG));

    assertThat(editor(market, query, 1, 2).replan().profit()).isEqualTo(20 * 100 * 100);
  }

  @Test
  void aRouteThatEarnsNothingIsShownWithoutCargo() {
    HandMadeMarket market = pair(50, 90);

    RoutePlan plan =
        editor(market, query(RouteObjective.PROFIT_PER_HOUR, ship(20, null)), 1, 2).replan();

    assertThat(plan.lots()).isEmpty();
    assertThat(plan.stops()).extracting(PlannedStop::terminalId).containsExactly(id(1), id(2));
  }

  @Test
  void cargoBoughtBeforeAnAppendStaysAndMayBeSoldAtTheNewStop() {
    HandMadeMarket market =
        chain().buys(4, ORE, 500, 30).sells(3, GAS, 100, 50).buys(4, GAS, 300, 50);
    RouteQuery query = query(RouteObjective.MAX_PROFIT, ship(40, null));
    List<WantedLot> before = List.of(wanted(ORE, 0, 2, 40));

    RoutePlan plan = editor(market, query, 1, 2, 3, 4).holdBefore(new HeldLots(2, before));

    assertThat(plan.lots())
        .containsExactlyInAnyOrder(
            lot(ORE, 0, 2, 10, 100, 200),
            lot(ORE, 0, 3, 30, 100, 500),
            lot(GAS, 2, 3, 10, 100, 300));
  }

  @Test
  void cargoHeldBeforeAnAppendIsNotLeftBehindForItsLoadingTime() {
    HandMadeMarket market = chain().sells(1, GAS, 100, 500).buys(3, GAS, 101, 500);
    RouteQuery query = query(RouteObjective.PROFIT_PER_HOUR, ship(500, null));
    List<RouteLot> before = List.of(lot(ORE, 0, 2, 50, 100, 200), lot(GAS, 0, 2, 400, 100, 101));

    assertThat(editor(market, query, 1, 2, 3).replan().lots())
        .extracting(RouteLot::commodityId)
        .containsExactly(id(ORE));
    assertThat(editor(market, query, 1, 2, 3).holdBefore(new HeldLots(1, wanted(before))).lots())
        .containsExactlyInAnyOrderElementsOf(before);
  }

  @Test
  void cargoIsOfferedOnlyWhereBothOfItsSidesStillTrade() {
    RouteEditor editor = editor(chain(), query(RouteObjective.MAX_PROFIT, ship(20, null)), 1, 2, 3);

    assertThat(editor.isOffered(wanted(ORE, 0, 2, 1))).isTrue();
    assertThat(editor.isOffered(wanted(ORE, 0, 1, 1))).isFalse();
    assertThat(editor.isOffered(wanted(ORE, 1, 2, 1))).isFalse();
    assertThat(editor.isOffered(wanted(GAS, 0, 2, 1))).isFalse();
  }

  @Test
  void alternativesFillTheFreedHoldAndCashAndLeaveTheRest() {
    HandMadeMarket market =
        chain().sells(1, GAS, 200, 500).buys(2, GAS, 260, 500).buys(3, GAS, 290, 15);
    RouteQuery query = query(RouteObjective.MAX_PROFIT, ship(60, 9_000L));
    List<WantedLot> kept = List.of(wanted(ORE, 0, 2, 50));
    RouteEditor editor = editor(market, query, 1, 2, 3);

    List<ExtraTrade> alternatives = editor.alternatives(kept, 0);

    assertThat(alternatives)
        .containsExactly(extra(0, 2, 10, 200, 290, 200, 290), extra(0, 1, 10, 200, 260, 200, 260));
    assertThat(editor.add(kept, List.of(taken(GAS, 0, 2, 10))).orElseThrow().lots())
        .containsExactlyInAnyOrder(lot(ORE, 0, 2, 50, 100, 200), lot(GAS, 0, 2, 10, 200, 290));
  }

  @Test
  void alternativesNameTheirCautiousAndTheirExpectedPrices() {
    HandMadeMarket market =
        chain().sells(1, GAS, 200, 500).buys(2, GAS, 260, 500).buys(3, GAS, 210, 500);
    RouteQuery query = query(RouteObjective.MAX_PROFIT, ship(60, null));

    assertThat(
            editor(market.safetyMargin(10), query, 1, 2, 3)
                .alternatives(List.of(wanted(ORE, 0, 2, 50)), 0))
        .containsExactly(extra(0, 1, 10, 220, 234, 200, 260));
  }

  @Test
  void aTradeThatNoLongerFitsIsNotAdded() {
    HandMadeMarket market = chain().sells(1, GAS, 200, 500).buys(3, GAS, 290, 15);
    RouteEditor editor = editor(market, query(RouteObjective.MAX_PROFIT, ship(60, null)), 1, 2, 3);
    List<WantedLot> kept = List.of(wanted(ORE, 0, 2, 50));

    assertThat(editor.add(kept, List.of(taken(GAS, 0, 2, 11)))).isEmpty();
    assertThat(editor.add(kept, List.of(taken(GAS, 0, 2, 6), taken(GAS, 0, 2, 5)))).isEmpty();
    assertThat(editor.add(kept, List.of(taken(GAS, 0, 1, 1)))).isEmpty();
    assertThat(editor.add(kept, List.of(taken(999, 0, 2, 1)))).isEmpty();
  }

  /** Ore from the first terminal to the third, with a stop that trades nothing between them. */
  private static HandMadeMarket chain() {
    return new HandMadeMarket()
        .terminal(1, 11, LoadingMode.AUTO_LOAD)
        .terminal(2, 12, LoadingMode.AUTO_LOAD)
        .terminal(3, 13, LoadingMode.AUTO_LOAD)
        .terminal(4, 14, LoadingMode.AUTO_LOAD)
        .sells(1, ORE, 100, 50)
        .buys(3, ORE, 200, 50);
  }

  private static HandMadeMarket pair(int stock, long salePrice) {
    return new HandMadeMarket()
        .terminal(1, 11, LoadingMode.AUTO_LOAD)
        .terminal(2, 12, LoadingMode.AUTO_LOAD)
        .sells(1, ORE, 100, stock)
        .buys(2, ORE, salePrice, stock);
  }

  private static List<WantedLot> wanted(List<RouteLot> lots) {
    return lots.stream().map(RouteLot::wanted).toList();
  }

  private static WantedLot wanted(int commodity, int buyStop, int sellStop, int scu) {
    return new WantedLot(id(commodity), buyStop, sellStop, List.of(scu));
  }

  private static RouteLot lot(
      int commodity, int buyStop, int sellStop, int scu, long purchasePrice, long salePrice) {
    return new RouteLot(
        id(commodity), buyStop, sellStop, List.of(scu), purchasePrice * 100, salePrice * 100);
  }

  private static ExtraTrade extra(
      int buyStop,
      int sellStop,
      int scu,
      long cautiousPurchase,
      long cautiousSale,
      long purchase,
      long sale) {
    return new ExtraTrade(
        id(GAS),
        new CargoLot(1, buyStop, sellStop, scu, cautiousPurchase * 100, cautiousSale * 100),
        new CargoLot(1, buyStop, sellStop, scu, purchase * 100, sale * 100));
  }

  private static RouteTakenTrade taken(int commodity, int buyStop, int sellStop, int scu) {
    return new RouteTakenTrade(id(commodity), buyStop, sellStop, scu);
  }

  private static RouteQuery query(RouteObjective objective, RouteShip ship) {
    return RouteInstances.query(List.of(ship), 4, false, objective);
  }

  private static RouteEditor editor(HandMadeMarket market, RouteQuery query, int... stops) {
    List<UUID> ids = Arrays.stream(stops).mapToObj(HandMadeMarket::id).toList();
    return new RouteEditor(
        query.withForcedTerminalIds(Set.copyOf(ids)),
        market.snapshot(),
        HandMadeMarket.legs(),
        ids,
        () -> false);
  }

  @Test
  void aStoppedPlanKeepsCargoThatDoesNotPay() {
    int longer = 0;
    for (int seed = 0; seed < 40; seed++) {
      RouteInstances.Market market = RouteInstances.market(seed, 12, 20);
      List<UUID> stops = market.terminalIds().subList(0, 5);
      RouteQuery query =
          RouteInstances.query(fleet(seed, 1, false), 5, false, RouteObjective.PROFIT_PER_HOUR)
              .withForcedTerminalIds(Set.copyOf(stops));

      RoutePlan full =
          new RouteEditor(query, market.snapshot(), market.legs(), stops, () -> false).replan();
      RoutePlan stopped =
          new RouteEditor(query, market.snapshot(), market.legs(), stops, () -> true).replan();

      longer += stopped.lots().size() > full.lots().size() ? 1 : 0;
    }
    assertThat(longer).isPositive();
  }

  private static RouteEditor editor(
      RouteInstances.Market market, RouteQuery query, List<UUID> stops) {
    return new RouteEditor(
        query.withForcedTerminalIds(Set.copyOf(stops)),
        market.snapshot(),
        market.legs(),
        stops,
        () -> false);
  }

  private static List<RoutePlan> search(RouteInstances.Market market, RouteQuery query) {
    return new RouteSearch(query, market.snapshot(), market.legs(), EFFORT, () -> false)
        .run(_ -> {})
        .routes();
  }

  private static List<UUID> stopsOf(RoutePlan plan, boolean roundTrip) {
    List<UUID> landings = plan.stops().stream().map(PlannedStop::terminalId).toList();
    return roundTrip ? landings.subList(0, landings.size() - 1) : landings;
  }

  private static List<RouteShip> fleet(int seed, int ships, boolean limited) {
    SplittableRandom random = new SplittableRandom(seed);
    return IntStream.range(0, ships).mapToObj(_ -> RouteInstances.ship(random, limited)).toList();
  }
}
