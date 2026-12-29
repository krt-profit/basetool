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
import static org.assertj.core.api.Assertions.within;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingTimes;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** The quality of the search on a seeded corpus (REQ-TRADE-045). */
class SearchQualityTest {

  private static final int INSTANCES = 10;
  private static final int LONGEST = 10;
  private static final int LONG_INSTANCES = 4;

  private static final double WORST_SHARE = 0.99;
  private static final double OPTIMAL_SHARE = 0.9;

  /** What a member may ask for beside ships, stops and objective. */
  @RequiredArgsConstructor
  private enum Wish {
    NOTHING((query, _) -> query),
    START((query, ids) -> RouteInstances.through(query, ids.get(3), null, Set.of())),
    END((query, ids) -> RouteInstances.through(query, null, ids.get(5), Set.of())),
    START_AND_END((query, ids) -> RouteInstances.through(query, ids.get(3), ids.get(5), Set.of())),
    FORCED((query, ids) -> RouteInstances.through(query, null, null, Set.of(ids.get(1)))),
    PINNED((query, ids) -> query.withPinnedPositions(Map.of(ids.get(3), 0, ids.get(5), 2))),
    THREE_RUNS((query, _) -> RouteInstances.repeated(query, 3));

    private final BiFunction<RouteQuery, List<UUID>, RouteQuery> added;

    private RouteQuery addTo(RouteQuery query, RouteInstances.Market market) {
      return added.apply(query, market.terminalIds());
    }
  }

  @ParameterizedTest(
      name = "{0}, {1} ships, limited cash {2}, round trip {3}, instances from {4}, margin {5}")
  @CsvSource({
    "MAX_PROFIT, 1, true, false, 0, 0",
    "MAX_PROFIT, 1, false, true, 0, 0",
    "MAX_PROFIT, 3, true, false, 20, 0",
    "PROFIT_PER_HOUR, 1, true, true, 0, 0",
    "PROFIT_PER_HOUR, 2, false, false, 0, 0",
    "PROFIT_PER_HOUR, 2, true, false, 10, 0",
    "FASTEST, 2, true, false, 30, 0",
    "MAX_PROFIT, 2, true, false, 0, 5"
  })
  @DisplayName("up to four stops the search comes close to trying every order")
  void theSearchComesCloseToTryingEveryOrder(
      RouteObjective objective,
      int ships,
      boolean limited,
      boolean roundTrip,
      int first,
      int margin) {
    Tally tally = new Tally();
    for (int i = first; i < first + INSTANCES; i++) {
      RouteInstances.Market market = RouteInstances.market(i, 10, 12).withSafetyMargin(margin);
      RouteQuery query = RouteInstances.query(fleet(i, ships, limited), 4, roundTrip, objective);
      tally.compare("instance " + i, query, market);
    }
    tally.assertGood();
  }

  @ParameterizedTest(name = "{0}, {1} ships, instance {2}")
  @CsvSource({
    "MAX_PROFIT, 2, 103",
    "MAX_PROFIT, 2, 1043",
    "MAX_PROFIT, 2, 1874",
    "MAX_PROFIT, 3, 373",
    "MAX_PROFIT, 3, 808",
    "MAX_PROFIT, 3, 1043",
    "MAX_PROFIT, 3, 1741",
    "PROFIT_PER_HOUR, 2, 1073",
    "PROFIT_PER_HOUR, 2, 1547",
    "PROFIT_PER_HOUR, 3, 1974",
    "FASTEST, 2, 523"
  })
  @DisplayName("a convoy short of cash gets the route its common purse rates too low")
  void aConvoyShortOfCashGetsTheRouteItsCommonPurseRatesTooLow(
      RouteObjective objective, int ships, int instance) {
    Tally tally = new Tally();
    RouteQuery query = RouteInstances.query(fleet(instance, ships, true), 4, false, objective);

    tally.compare("instance " + instance, query, RouteInstances.market(instance, 10, 12));

    tally.assertGood();
  }

  @ParameterizedTest(name = "{0} ships, instance {1}")
  @CsvSource({"3, 48", "2, 49", "3, 54", "2, 87", "3, 100", "3, 103"})
  @DisplayName("a convoy with a time limit can afford its best trades among sixty terminals")
  void aConvoyWithATimeLimitCanAffordItsBestTrades(int ships, int instance) {
    Tally tally = new Tally();
    RouteQuery query =
        RouteInstances.query(fleet(instance, ships, true), 3, false, RouteObjective.MAX_PROFIT);

    tally.compare(
        "instance " + instance,
        RouteInstances.within(query, Duration.ofMinutes(45)),
        RouteInstances.market(instance, 60, 40));

    tally.assertGood();
  }

  @ParameterizedTest(name = "{0} ships, instance {1}")
  @CsvSource({"2, 38", "2, 43", "2, 80", "3, 38", "3, 41"})
  @DisplayName("a convoy ranks short routes by what its ships can pay among sixty terminals")
  void aConvoyRanksShortRoutesByWhatItsShipsCanPay(int ships, int instance) {
    Tally tally = new Tally();
    RouteQuery query =
        RouteInstances.query(fleet(instance, ships, true), 3, false, RouteObjective.MAX_PROFIT);

    tally.compare("instance " + instance, query, RouteInstances.market(instance, 60, 40));

    tally.assertGood();
  }

  @ParameterizedTest
  @EnumSource
  @DisplayName("a safety margin finds the routes of a market with the cautious prices")
  void aSafetyMarginFindsTheRoutesOfAMarketWithTheCautiousPrices(RouteObjective objective) {
    for (int i = 0; i < 2 * INSTANCES; i++) {
      RouteInstances.Market market = RouteInstances.market(i, 10, 12).withSafetyMargin(5);
      RouteQuery query = RouteInstances.query(fleet(i, 2, true), 4, false, objective);

      assertThat(search(query, market).answers((_, _) -> {}))
          .as("instance %d", i)
          .isEqualTo(search(query, market.atCautiousPrices()).answers((_, _) -> {}));
    }
  }

  @ParameterizedTest
  @EnumSource
  @DisplayName("among sixty terminals three stops come close to trying every order")
  void amongManyTerminalsTheSearchComesCloseToTryingEveryOrder(RouteObjective objective) {
    Tally tally = new Tally();
    for (int i = 0; i < 2; i++) {
      RouteInstances.Market market = RouteInstances.market(200 + i, 60, 40);
      for (Wish wish : Wish.values()) {
        List<RouteShip> ships = fleet(i, 1 + i, wish == Wish.NOTHING || wish == Wish.END);
        RouteQuery query = RouteInstances.query(ships, 3, i == 1, objective);
        tally.compare(wish + " " + i, wish.addTo(query, market), market);
      }
    }
    tally.assertGood();
  }

  @Test
  @DisplayName("with one named stop a trade between two others is found at three stops")
  void withOneNamedStopThreeStopsComeCloseToTryingEveryOrder() {
    Tally tally = new Tally();
    for (int i = 0; i < 40; i++) {
      RouteInstances.Market market = RouteInstances.market(300 + i, 60, 30);
      RouteQuery query =
          RouteInstances.query(fleet(i, 1, false), 3, false, RouteObjective.MAX_PROFIT);
      tally.compare("instance " + i, Wish.START.addTo(query, market), market);
    }
    tally.assertGood();
  }

  @ParameterizedTest(
      name = "{0}, {1} ships, limited cash {2}, round trip {3}, within {4} min, margin {5}")
  @CsvSource({
    "MAX_PROFIT, 1, false, false, , 0",
    "MAX_PROFIT, 2, true, false, , 0",
    "MAX_PROFIT, 1, false, false, 45, 0",
    "MAX_PROFIT, 2, false, true, 60, 0",
    "PROFIT_PER_HOUR, 1, true, false, , 0",
    "PROFIT_PER_HOUR, 2, true, true, , 0",
    "FASTEST, 1, false, false, , 0",
    "MAX_PROFIT, 2, true, false, , 5",
    "PROFIT_PER_HOUR, 1, true, false, , 5"
  })
  @DisplayName("no route in whole boxes worked out beside the engine is clearly better")
  void noRouteWorkedOutBesideTheEngineIsClearlyBetter(
      RouteObjective objective,
      int ships,
      boolean limited,
      boolean roundTrip,
      @Nullable Integer minutes,
      int margin) {
    int answered = 0;
    for (int i = 0; i < 12; i++) {
      RouteInstances.Market market =
          RouteInstances.wholeBoxes(400 + i, 6, 4).withSafetyMargin(margin);
      RouteQuery query = wholeBoxQuery(i, objective, ships, limited, roundTrip);
      query = minutes == null ? query : RouteInstances.within(query, Duration.ofMinutes(minutes));

      List<RoutePlan> found = search(query, market).run(_ -> {}).routes();

      double reference = WholeBoxReference.best(market, query);
      if (reference == Double.NEGATIVE_INFINITY) {
        continue;
      }
      answered++;
      assertThat(found).as("instance %d", i).isNotEmpty();
      RoutePlan best = found.getFirst();
      double value = WholeBoxReference.rate(market, query, best);
      assertThat(share(objective, value, reference))
          .as("instance %d", i)
          .isGreaterThanOrEqualTo(WORST_SHARE);
      assertThat(RouteGoal.of(query).value(best.profit(), best.seconds().orElseThrow()))
          .as("what the engine says of instance %d", i)
          .isCloseTo(value, within(Math.abs(value) * 1e-9));
    }
    assertThat(answered).as("instances with a route").isGreaterThan(6);
  }

  private static RouteQuery wholeBoxQuery(
      int seed, RouteObjective objective, int ships, boolean limited, boolean roundTrip) {
    SplittableRandom random = new SplittableRandom(seed);
    RouteShip ship =
        RouteInstances.ship(
            WholeBoxReference.BOX * random.nextInt(2, 5),
            limited ? random.nextLong(100_000, 3_000_000) : null);
    return RouteInstances.query(Collections.nCopies(ships, ship), 3, roundTrip, objective);
  }

  @ParameterizedTest
  @EnumSource
  @DisplayName("allowing one more stop never gives a worse route")
  void oneMoreStopNeverGivesAWorseRoute(RouteObjective objective) {
    for (int i = 0; i < LONG_INSTANCES; i++) {
      RouteInstances.Market market = RouteInstances.market(100 + i, 12, 12);
      List<RouteShip> ships = fleet(i, 1 + i % 3, i % 2 == 1);
      RouteQuery query = RouteInstances.query(ships, LONGEST, i % 4 == 3, objective);
      List<Double> byLength = new ArrayList<>();

      search(query, market)
          .answers((_, found) ->
              byLength.add(found.isEmpty() ? Double.NEGATIVE_INFINITY : found.getFirst().value()));

      assertThat(byLength).as("instance %d", i).hasSize(LONGEST - 1);
      double tolerance = RouteGoal.of(query).tolerance();
      for (int length = 1; length < byLength.size(); length++) {
        assertThat(byLength.get(length))
            .as("instance %d with %d stops", i, length + 2)
            .isGreaterThanOrEqualTo(byLength.get(length - 1) - tolerance);
      }
    }
  }

  @ParameterizedTest
  @EnumSource
  @DisplayName("on its way a search has the answers of a request for fewer stops")
  void onItsWayASearchHasTheAnswersOfAShorterRequest(RouteObjective objective) {
    RouteInstances.Market market = RouteInstances.market(110, 12, 12);
    List<RouteShip> ships = fleet(1, 2, true);
    List<List<EvaluatedRoute>> onTheWay = new ArrayList<>();

    search(RouteInstances.query(ships, 6, false, objective), market)
        .answers((_, found) -> onTheWay.add(found));

    for (int stops = 2; stops <= 6; stops++) {
      assertThat(onTheWay.get(stops - 2))
          .as("up to %d stops", stops)
          .isEqualTo(
              search(RouteInstances.query(ships, stops, false, objective), market)
                  .answers((_, _) -> {}));
    }
  }

  /** Compares searches with trying every order. */
  private static final class Tally {

    private int asked;
    private int answered;
    private int optimal;

    private void compare(String name, RouteQuery query, RouteInstances.Market market) {
      asked++;
      EvaluatedRoute reference = tryEveryOrder(query, market);
      List<EvaluatedRoute> found = search(query, market).answers((_, _) -> {});
      if (reference == null) {
        assertThat(found).as(name).isEmpty();
        return;
      }
      assertThat(found).as(name).isNotEmpty();
      double value = found.getFirst().value();
      assertThat(share(query.objective(), value, reference.value()))
          .as(name)
          .isGreaterThanOrEqualTo(WORST_SHARE);
      answered++;
      optimal += reference.value() - value <= RouteGoal.of(query).tolerance() ? 1 : 0;
    }

    private void assertGood() {
      assertThat(answered).as("instances with a route").isGreaterThan(asked / 2);
      assertThat((double) optimal / answered)
          .as("share of optimal routes")
          .isGreaterThanOrEqualTo(OPTIMAL_SHARE);
    }
  }

  private static double share(RouteObjective objective, double found, double reference) {
    return objective == RouteObjective.FASTEST ? reference / found : found / reference;
  }

  private static List<RouteShip> fleet(int seed, int ships, boolean limited) {
    SplittableRandom random = new SplittableRandom(4_500 + seed);
    return IntStream.range(0, ships).mapToObj(_ -> RouteInstances.ship(random, limited)).toList();
  }

  private static RouteSearch search(RouteQuery query, RouteInstances.Market market) {
    return new RouteSearch(
        query, market.snapshot(), market.legs(), SearchEffort.THOROUGH, () -> false);
  }

  /** Evaluates every order the request allows that trades at each stop nobody named. */
  @Nullable
  private static EvaluatedRoute tryEveryOrder(RouteQuery query, RouteInstances.Market data) {
    RouteMarket market = RouteMarket.of(query, data.snapshot());
    StopRules rules = new StopRules(query, market);
    RouteGoal goal = RouteGoal.of(query);
    RouteClock clock =
        new RouteClock(
            query,
            market,
            new LoadingTimes(data.snapshot().loading(), query.places().loadingModes()),
            data.legs());
    RouteEvaluator evaluator =
        new RouteEvaluator(query, market, clock, goal, Set.copyOf(rules.required()));
    EvaluatedRoute best = null;
    List<StopOrder> orders = List.of(StopOrder.EMPTY);
    for (int size = 1; size <= query.maxStops(); size++) {
      orders = longer(orders, market.stops().size());
      for (StopOrder order : orders) {
        double bound =
            size > 1 && rules.allows(order)
                ? evaluator.bound(order).orElse(RouteGoal.NO_ANSWER)
                : RouteGoal.NO_ANSWER;
        if (bound > (best == null ? RouteGoal.NO_ANSWER : best.value())) {
          EvaluatedRoute paid =
              evaluator.payable(evaluator.evaluate(order, RouteGoal.NO_ANSWER).orElseThrow());
          boolean better = best == null || paid.value() > best.value();
          boolean busy =
              IntStream.range(0, order.size())
                  .allMatch(position ->
                      clock.tradesAt(paid, position)
                          || rules.required().contains(order.at(position)));
          best = goal.isMetBy(paid.profit(), paid.seconds()) && busy && better ? paid : best;
        }
      }
    }
    return best;
  }

  private static List<StopOrder> longer(List<StopOrder> orders, int stops) {
    List<StopOrder> longer = new ArrayList<>();
    for (StopOrder order : orders) {
      for (int stop = 0; stop < stops; stop++) {
        if (!order.contains(stop)) {
          longer.add(order.insert(order.size(), stop));
        }
      }
    }
    return longer;
  }
}
