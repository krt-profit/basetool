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
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The terminals for one more stop, against planning every one of them (REQ-TRADE-044, block 3). */
class CandidateSearchTest {

  private static final int SHOWN = 10;

  @ParameterizedTest(name = "{0}, {1} ships, limited cash {2}, at position {3}")
  @CsvSource({
    "MAX_PROFIT, 1, true, 1",
    "MAX_PROFIT, 2, true, 2",
    "PROFIT_PER_HOUR, 1, false, 0",
    "PROFIT_PER_HOUR, 3, true, 3",
    "FASTEST, 1, true, 3"
  })
  void theBestTenAreThoseOfPlanningEveryTerminal(
      RouteObjective objective, int ships, boolean limited, int position) {
    int compared = 0;
    for (int seed = 0; seed < 4; seed++) {
      RouteInstances.Market market = RouteInstances.market(seed, 40, 30);
      List<UUID> route = market.terminalIds().subList(3, 6);
      RouteQuery query =
          named(RouteInstances.query(fleet(seed, ships, limited), 4, false, objective), route);

      List<StopSuggestion> found =
          candidates(
              market, query, new CandidateQuestion(route, position, null, null, false), Set.of());

      List<RoutePlan> reference =
          market.terminalIds().stream()
              .filter(id -> !route.contains(id))
              .map(id -> with(route, position, id))
              .map(stops -> editor(market, query, stops).replan())
              .filter(plan -> !plan.stops().get(position).trades().isEmpty())
              .sorted(
                  Comparator.comparingDouble((RoutePlan plan) -> rate(objective, plan)).reversed())
              .limit(SHOWN)
              .toList();
      compared += reference.size();
      assertThat(ranked(found, StopSuggestion::rank))
          .extracting(suggestion -> rate(objective, suggestion.route()))
          .isEqualTo(reference.stream().map(plan -> rate(objective, plan)).toList());
      assertThat(found)
          .allSatisfy(s ->
              assertThat(s.route())
                  .isEqualTo(
                      editor(market, query, with(route, position, terminalOf(s, position)))
                          .replan()));
    }
    assertThat(compared).isGreaterThan(2 * SHOWN);
  }

  @Test
  void theOnwardHopIsTheBestOfAllWithTheCashEarnedSoFar() {
    for (int seed = 0; seed < 4; seed++) {
      RouteInstances.Market market = RouteInstances.market(seed, 30, 20);
      List<UUID> route = market.terminalIds().subList(3, 5);
      RouteShip ship = RouteInstances.ship(174, 200_000L);
      RouteQuery query =
          named(RouteInstances.query(List.of(ship), 6, false, RouteObjective.MAX_PROFIT), route);

      List<StopSuggestion> found =
          candidates(market, query, new CandidateQuestion(route, 2, null, null, true), Set.of());

      assertThat(found).anyMatch(suggestion -> suggestion.onward() != null);
      for (StopSuggestion suggestion : found) {
        UUID from = terminalOf(suggestion, 2);
        long cash = ship.startingCapital() * 100 + suggestion.route().profit();
        assertThat(suggestion.onward() == null ? 0 : suggestion.onward().profit())
            .isEqualTo(
                market.terminalIds().stream()
                    .filter(to -> !route.contains(to) && !to.equals(from))
                    .mapToLong(to -> hop(market, cash, from, to))
                    .max()
                    .orElseThrow());
      }
      assertThat(ranked(found, StopSuggestion::onwardRank))
          .hasSize(SHOWN)
          .extracting(s -> s.route().profit() + (s.onward() == null ? 0 : s.onward().profit()))
          .isSortedAccordingTo(Comparator.reverseOrder());
    }
  }

  @Test
  void theOnwardHopRespectsTheBudgetOfEachLimitedShip() {
    var market =
        new HandMadeMarket()
            .terminal(1, 11, LoadingMode.AUTO_LOAD)
            .terminal(2, 12, LoadingMode.AUTO_LOAD)
            .terminal(3, 13, LoadingMode.AUTO_LOAD)
            .sells(2, 100, 100, 1)
            .sells(2, 101, 100, 1)
            .buys(3, 100, 110, 1)
            .buys(3, 101, 120, 1);
    var route = List.of(HandMadeMarket.id(1));
    var request =
        named(
            RouteInstances.query(
                List.of(RouteInstances.ship(1, 1L), RouteInstances.ship(2, null)),
                2,
                false,
                RouteObjective.MAX_PROFIT),
            route);
    for (int limit : List.of(1, 0)) {
      var query = request.withCommodities(request.commodities().withMaxDistinctCommodities(limit));
      var best =
          candidates(
                  new RouteInstances.Market(market.snapshot(), HandMadeMarket.legs()),
                  query,
                  new CandidateQuestion(route, 1, null, null, true),
                  Set.of())
              .getFirst();
      assertThat(best.onward()).isNotNull().returns(limit == 1 ? 2000L : 3000L, OnwardHop::profit);
    }
  }

  @Test
  void theOnwardHopTellsWhatItEarnsWithAndWithoutTheSafetyMargin() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, LoadingMode.LOADING_DOCK)
            .terminal(2, 12, LoadingMode.LOADING_DOCK)
            .terminal(3, 13, LoadingMode.LOADING_DOCK)
            .sells(1, 100, 100, 50)
            .buys(2, 100, 200, 50)
            .sells(2, 101, 100, 50)
            .buys(3, 101, 200, 50)
            .safetyMargin(10);
    List<UUID> route = List.of(HandMadeMarket.id(1));
    RouteQuery query =
        named(
            RouteInstances.query(
                List.of(RouteInstances.ship(20, null)), 2, false, RouteObjective.MAX_PROFIT),
            route);

    StopSuggestion best =
        candidates(
                new RouteInstances.Market(market.snapshot(), HandMadeMarket.legs()),
                query,
                new CandidateQuestion(route, 1, null, null, true),
                Set.of())
            .getFirst();

    assertThat(best.onward())
        .isNotNull()
        .returns(20L * (180 - 110) * 100, OnwardHop::profit)
        .returns(20L * 100 * 100, OnwardHop::expectedProfit);
  }

  @Test
  void aRouteOverTheTimeLimitComesLastAndSaysSo() {
    HandMadeMarket market =
        new HandMadeMarket()
            .terminal(1, 11, LoadingMode.LOADING_DOCK)
            .terminal(2, 12, LoadingMode.LOADING_DOCK)
            .terminal(3, 13, LoadingMode.LOADING_DOCK)
            .sells(1, 100, 100, 50)
            .buys(2, 100, 200, 50)
            .buys(3, 100, 900, 50);
    LegTimes legs = (_, to) -> to.equals(HandMadeMarket.id(3)) ? 9_000 : HandMadeMarket.LEG;
    List<UUID> route = List.of(HandMadeMarket.id(1));
    RouteQuery query =
        RouteInstances.within(
            named(
                RouteInstances.query(
                    List.of(RouteInstances.ship(50, null)), 4, false, RouteObjective.MAX_PROFIT),
                route),
            Duration.ofHours(1));

    List<StopSuggestion> found =
        new CandidateSearch(
                query,
                market.snapshot(),
                legs,
                new CandidateQuestion(route, 1, null, null, false),
                Set.of(),
                () -> false)
            .run();

    assertThat(ranked(found, StopSuggestion::rank))
        .extracting(s -> terminalOf(s, 1), StopSuggestion::overTimeLimit)
        .containsExactly(tuple(HandMadeMarket.id(2), false), tuple(HandMadeMarket.id(3), true));
  }

  @Test
  void aForcedTerminalIsShownHoweverItRanks() {
    RouteInstances.Market market = RouteInstances.market(3, 40, 30);
    List<UUID> route = market.terminalIds().subList(3, 6);
    RouteQuery query =
        named(
            RouteInstances.query(
                List.of(RouteInstances.ship(174, null)), 4, false, RouteObjective.MAX_PROFIT),
            route);
    CandidateQuestion question = new CandidateQuestion(route, 1, null, null, false);
    List<UUID> usual =
        candidates(market, query, question, Set.of()).stream().map(s -> terminalOf(s, 1)).toList();
    UUID forced =
        market.terminalIds().stream()
            .filter(id -> !usual.contains(id) && !route.contains(id))
            .findFirst()
            .orElseThrow();

    List<StopSuggestion> found = candidates(market, query, question, Set.of(forced));

    assertThat(found).hasSize(SHOWN + 1);
    assertThat(found)
        .filteredOn(s -> terminalOf(s, 1).equals(forced))
        .singleElement()
        .satisfies(s -> assertThat(s.rank()).isNull());
  }

  @Test
  void aSearchForABuyerNamesOnlyTerminalsThatBuyTheCommodity() {
    RouteInstances.Market market = RouteInstances.market(3, 40, 30);
    List<UUID> route = market.terminalIds().subList(3, 6);
    RouteQuery query =
        named(
            RouteInstances.query(
                List.of(RouteInstances.ship(174, null)), 4, false, RouteObjective.MAX_PROFIT),
            route);
    UUID commodity = market.snapshot().commodities().keySet().stream().sorted().toList().get(4);
    Set<UUID> buyers =
        market.snapshot().offers().stream()
            .filter(
                offer -> offer.side() == TradeSide.SALE && offer.commodityId().equals(commodity))
            .map(RouteOffer::terminalId)
            .collect(Collectors.toSet());

    List<StopSuggestion> found =
        candidates(
            market, query, new CandidateQuestion(route, 2, null, commodity, false), Set.of());

    assertThat(found).isNotEmpty().allMatch(s -> buyers.contains(terminalOf(s, 2)));
    assertThat(
            candidates(
                market,
                query,
                new CandidateQuestion(route, 2, null, HandMadeMarket.id(9), false),
                Set.of()))
        .isEmpty();
  }

  @Test
  void cargoThatStaysIsThatOfEverySuggestion() {
    RouteInstances.Market market = RouteInstances.market(5, 40, 30);
    List<UUID> route = market.terminalIds().subList(3, 7);
    RouteQuery query =
        named(
            RouteInstances.query(fleet(5, 2, true), 5, false, RouteObjective.PROFIT_PER_HOUR),
            route);
    List<RouteLot> lots = editor(market, query, route).replan().lots();
    List<RouteLot> held = lots.stream().filter(lot -> lot.buyStop() < 3).toList();
    assertThat(held).isNotEmpty();

    List<StopSuggestion> found =
        candidates(
            market,
            query,
            new CandidateQuestion(
                route,
                4,
                new HeldLots(3, lots.stream().map(RouteLot::wanted).toList()),
                null,
                true),
            Set.of());

    assertThat(found)
        .isNotEmpty()
        .allSatisfy(s -> assertThat(bought(s.route().lots())).containsAllEntriesOf(bought(held)));
  }

  @Test
  void aStoppedComparisonEndsWithWhatItHas() {
    RouteInstances.Market market = RouteInstances.market(3, 40, 30);
    List<UUID> route = market.terminalIds().subList(3, 6);
    RouteQuery query =
        named(
            RouteInstances.query(
                List.of(RouteInstances.ship(174, null)), 4, false, RouteObjective.MAX_PROFIT),
            route);
    AtomicInteger asked = new AtomicInteger();

    List<StopSuggestion> found =
        new CandidateSearch(
                query,
                market.snapshot(),
                market.legs(),
                new CandidateQuestion(route, 1, null, null, false),
                Set.of(),
                () -> asked.incrementAndGet() > 5)
            .run();

    assertThat(found).hasSizeLessThanOrEqualTo(5);
    assertThat(asked).hasValue(6);
  }

  @Test
  void aConvoyStoppedWhileItComparesShowsTheBestSoFarPlannedShipByShip() {
    RouteInstances.Market market = RouteInstances.market(3, 40, 30);
    List<UUID> route = market.terminalIds().subList(3, 6);
    RouteQuery query =
        named(RouteInstances.query(fleet(3, 3, true), 4, false, RouteObjective.MAX_PROFIT), route);
    AtomicInteger asked = new AtomicInteger();

    List<StopSuggestion> found =
        new CandidateSearch(
                query,
                market.snapshot(),
                market.legs(),
                new CandidateQuestion(route, 3, null, null, false),
                Set.of(),
                () -> asked.incrementAndGet() > 20)
            .run();

    assertThat(found)
        .hasSize(3)
        .allSatisfy(suggestion ->
            assertThat(suggestion.route())
                .isEqualTo(
                    editor(market, query, with(route, 3, terminalOf(suggestion, 3))).replan()));
  }

  private static Map<List<Object>, List<Integer>> bought(List<RouteLot> lots) {
    return lots.stream()
        .collect(
            Collectors.toMap(
                lot -> List.of(lot.commodityId(), lot.buyStop()),
                RouteLot::scuPerShip,
                (one, other) ->
                    IntStream.range(0, one.size())
                        .mapToObj(ship -> one.get(ship) + other.get(ship))
                        .toList()));
  }

  /** What one hop earns with some cash. */
  private static long hop(RouteInstances.Market market, long cash, UUID from, UUID to) {
    RouteQuery query =
        RouteInstances.query(
            List.of(RouteInstances.ship(174, cash / 100)), 2, false, RouteObjective.MAX_PROFIT);
    return editor(market, query, List.of(from, to)).replan().profit();
  }

  private static double rate(RouteObjective objective, RoutePlan plan) {
    return objective == RouteObjective.MAX_PROFIT
        ? plan.profit()
        : plan.profit() * 3_600.0 / plan.seconds().orElseThrow();
  }

  private static List<StopSuggestion> ranked(
      List<StopSuggestion> found, Function<StopSuggestion, Integer> rank) {
    return found.stream()
        .filter(suggestion -> rank.apply(suggestion) != null)
        .sorted(Comparator.comparing(rank))
        .toList();
  }

  private static UUID terminalOf(StopSuggestion suggestion, int position) {
    return suggestion.route().stops().get(position).terminalId();
  }

  private static List<UUID> with(List<UUID> route, int position, UUID stop) {
    List<UUID> longer = new ArrayList<>(route);
    longer.add(position, stop);
    return longer;
  }

  private static RouteQuery named(RouteQuery query, List<UUID> stops) {
    return query.withForcedTerminalIds(Set.copyOf(stops));
  }

  private static RouteEditor editor(
      RouteInstances.Market market, RouteQuery query, List<UUID> stops) {
    return new RouteEditor(
        named(query, stops), market.snapshot(), market.legs(), stops, () -> false);
  }

  private static List<StopSuggestion> candidates(
      RouteInstances.Market market,
      RouteQuery query,
      CandidateQuestion question,
      Set<UUID> always) {
    return new CandidateSearch(
            query, market.snapshot(), market.legs(), question, always, () -> false)
        .run();
  }

  private static List<RouteShip> fleet(int seed, int ships, boolean limited) {
    SplittableRandom random = new SplittableRandom(seed);
    return IntStream.range(0, ships).mapToObj(_ -> RouteInstances.ship(random, limited)).toList();
  }
}
