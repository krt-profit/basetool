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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingTimes;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.IntStream;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** The quality of the search on a seeded corpus (REQ-TRADE-045). */
class SearchQualityTest {

  private static final int INSTANCES = 20;
  private static final int REFERENCE_STOPS = 4;
  private static final int TERMINALS = 10;
  private static final int COMMODITIES = 12;
  private static final int LONGEST = 10;
  private static final int LONG_INSTANCES = 4;

  private static final double WORST_SHARE = 0.99;
  private static final double OPTIMAL_SHARE = 0.9;

  @ParameterizedTest(name = "{0}, {1} ships, limited cash {2}, round trip {3}, instances from {4}")
  @CsvSource({
    "MAX_PROFIT, 1, false, false, 0",
    "MAX_PROFIT, 1, true, false, 0",
    "MAX_PROFIT, 1, false, true, 0",
    "MAX_PROFIT, 2, true, false, 0",
    "MAX_PROFIT, 3, true, false, 20",
    "PROFIT_PER_HOUR, 1, false, false, 0",
    "PROFIT_PER_HOUR, 1, true, false, 0",
    "PROFIT_PER_HOUR, 1, true, true, 0",
    "PROFIT_PER_HOUR, 2, false, false, 0",
    "PROFIT_PER_HOUR, 2, true, false, 0",
    "FASTEST, 1, false, false, 0",
    "FASTEST, 1, true, false, 0",
    "FASTEST, 2, true, false, 30"
  })
  @DisplayName("up to four stops the search comes close to trying every order")
  void theSearchComesCloseToTryingEveryOrder(
      RouteObjective objective, int ships, boolean limited, boolean roundTrip, int first) {
    int answered = 0;
    int optimal = 0;
    for (int i = first; i < first + INSTANCES; i++) {
      RouteInstances.Market market = RouteInstances.market(i, TERMINALS, COMMODITIES);
      RouteQuery query =
          RouteInstances.query(fleet(i, ships, limited), REFERENCE_STOPS, roundTrip, objective);

      EvaluatedRoute reference = tryEveryOrder(query, market);
      List<EvaluatedRoute> found = search(query, market);

      if (reference == null) {
        assertThat(found).as("instance %d", i).isEmpty();
        continue;
      }
      assertThat(found).as("instance %d", i).isNotEmpty();
      double share = share(objective, found.getFirst().value(), reference.value());
      assertThat(share).as("instance %d", i).isGreaterThanOrEqualTo(WORST_SHARE);
      answered++;
      double missed = reference.value() - found.getFirst().value();
      optimal += missed <= RouteGoal.of(query).tolerance() ? 1 : 0;
    }
    assertThat(answered).as("instances with a route").isGreaterThan(INSTANCES / 2);
    assertThat((double) optimal / answered)
        .as("share of optimal routes")
        .isGreaterThanOrEqualTo(OPTIMAL_SHARE);
  }

  @ParameterizedTest
  @EnumSource
  @DisplayName("allowing one more stop never gives a worse route")
  void oneMoreStopNeverGivesAWorseRoute(RouteObjective objective) {
    for (int i = 0; i < LONG_INSTANCES; i++) {
      RouteInstances.Market market = RouteInstances.market(100 + i, 12, 12);
      List<RouteShip> ships = fleet(i, 1 + i % 3, i % 2 == 1);
      double tolerance = RouteGoal.of(RouteInstances.query(ships, 2, false, objective)).tolerance();
      double previous = Double.NEGATIVE_INFINITY;
      for (int stops = 2; stops <= LONGEST; stops++) {
        List<EvaluatedRoute> found =
            search(RouteInstances.query(ships, stops, i % 4 == 3, objective), market);
        double value = found.isEmpty() ? Double.NEGATIVE_INFINITY : found.getFirst().value();
        assertThat(value)
            .as("instance %d with %d stops", i, stops)
            .isGreaterThanOrEqualTo(previous - tolerance);
        previous = value;
      }
    }
  }

  private static double share(RouteObjective objective, double found, double reference) {
    return objective == RouteObjective.FASTEST ? reference / found : found / reference;
  }

  private static List<RouteShip> fleet(int seed, int ships, boolean limited) {
    SplittableRandom random = new SplittableRandom(4_500 + seed);
    return IntStream.range(0, ships).mapToObj(_ -> RouteInstances.ship(random, limited)).toList();
  }

  private static List<EvaluatedRoute> search(RouteQuery query, RouteInstances.Market market) {
    return new RouteSearch(
            query, market.snapshot(), market.legs(), SearchEffort.THOROUGH, () -> false)
        .answers();
  }

  /** Evaluates every order of up to the asked number of stops that trades at each of them. */
  @Nullable
  private static EvaluatedRoute tryEveryOrder(RouteQuery query, RouteInstances.Market data) {
    RouteMarket market = RouteMarket.of(query, data.snapshot());
    RouteGoal goal = RouteGoal.of(query);
    RouteClock clock =
        new RouteClock(
            query,
            market,
            new LoadingTimes(data.snapshot().loading(), query.places().loadingModes()),
            data.legs());
    RouteEvaluator evaluator = new RouteEvaluator(query, market, clock, goal);
    EvaluatedRoute best = null;
    List<StopOrder> orders = List.of(StopOrder.EMPTY);
    for (int size = 1; size <= query.maxStops(); size++) {
      orders = longer(orders, market.stops().size());
      for (StopOrder order : orders) {
        double bound = evaluator.bound(order).orElse(RouteGoal.NO_ANSWER);
        if (bound > (best == null ? RouteGoal.NO_ANSWER : best.value())) {
          EvaluatedRoute paid = evaluator.payable(evaluator.evaluate(order, RouteGoal.NO_ANSWER));
          boolean better = best == null || paid.value() > best.value();
          boolean busy =
              IntStream.range(0, order.size()).allMatch(position -> clock.tradesAt(paid, position));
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
