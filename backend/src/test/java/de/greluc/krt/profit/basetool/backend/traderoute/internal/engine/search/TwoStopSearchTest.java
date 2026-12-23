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

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The exact search of two stops against every trip worked out beside it (REQ-TRADE-033). */
class TwoStopSearchTest {

  private static final int INSTANCES = 60;
  private static final SearchEffort EFFORT = new SearchEffort(5, 5, 8, 1, 8);

  @ParameterizedTest
  @EnumSource(
      value = LoadingMode.class,
      names = {"AUTO_LOAD", "LOADING_DOCK"})
  void maximumProfitFindsTheBestTripAndTheBestOnesBetweenOtherTerminals(LoadingMode mode) {
    SplittableRandom random = new SplittableRandom(33);
    for (int i = 0; i < INSTANCES; i++) {
      RouteInstances.Market market = RouteInstances.market(i, 14, 12).with(mode);
      RouteShip ship = RouteInstances.ship(random.nextInt(8, 1_200), null);

      assertThat(profits(search(market, ship, RouteObjective.MAX_PROFIT)))
          .as("instance %d", i)
          .isEqualTo(
              bestPerPair(
                      TwoStopReference.fullHolds(market, ship),
                      Comparator.comparingLong(TwoStopReference.Trip::profit))
                  .stream()
                  .map(TwoStopReference.Trip::profit)
                  .toList());
    }
  }

  @ParameterizedTest
  @EnumSource(
      value = LoadingMode.class,
      names = {"AUTO_LOAD", "LOADING_DOCK"})
  void profitPerHourFindsTheBestTripAndLeavesBehindWhatIsNotWorthItsLoading(LoadingMode mode) {
    SplittableRandom random = new SplittableRandom(34);
    for (int i = 0; i < INSTANCES; i++) {
      RouteInstances.Market market = RouteInstances.market(i, 14, 12).with(mode);
      RouteShip ship = RouteInstances.ship(random.nextInt(8, 1_200), null);

      List<RoutePlan> found = search(market, ship, RouteObjective.PROFIT_PER_HOUR);

      List<TwoStopReference.Trip> best =
          bestPerPair(
              TwoStopReference.fastMoney(market, ship),
              Comparator.comparingDouble(TwoStopReference.Trip::perHour));
      assertThat(found).as("instance %d", i).hasSameSizeAs(best);
      for (int rank = 0; rank < best.size(); rank++) {
        RoutePlan plan = found.get(rank);
        assertThat(plan.profit() * 3600.0 / plan.seconds().orElseThrow())
            .as("instance %d, rank %d", i, rank)
            .isCloseTo(best.get(rank).perHour(), within(100.0));
      }
    }
  }

  @Test
  void fastestFindsTheShortestTripThatEarnsTheMinimum() {
    for (int i = 0; i < INSTANCES; i++) {
      RouteInstances.Market market =
          RouteInstances.market(i, 14, 12).with(LoadingMode.LOADING_DOCK);
      RouteShip ship = RouteInstances.ship(400, null);

      List<RoutePlan> found = search(market, ship, RouteObjective.FASTEST);

      double shortest =
          TwoStopReference.fullHolds(market, ship).stream()
              .filter(trip -> trip.profit() >= 5_000_000)
              .mapToDouble(TwoStopReference.Trip::seconds)
              .min()
              .orElse(Double.NaN);
      if (Double.isNaN(shortest)) {
        assertThat(found).as("instance %d", i).isEmpty();
      } else {
        assertThat(found.getFirst().seconds().orElseThrow())
            .as("instance %d", i)
            .isCloseTo(shortest, within(0.5));
      }
    }
  }

  @Test
  void withLimitedCashTheBestTripStaysBelowEveryCargoTriedByLessThanARoundedScuPerCommodity() {
    SplittableRandom random = new SplittableRandom(35);
    int bound = 0;
    for (int i = 0; i < INSTANCES; i++) {
      RouteInstances.Market market = RouteInstances.market(i, 8, 5).with(LoadingMode.AUTO_LOAD);
      RouteShip rich = RouteInstances.ship(12, null);
      RouteShip poor = RouteInstances.ship(12, random.nextLong(200, 60_000));

      long best = TwoStopReference.bestWithCash(market, poor);
      List<RoutePlan> found = search(market, poor, RouteObjective.MAX_PROFIT);

      long profit = found.isEmpty() ? 0 : found.getFirst().profit();
      assertThat(profit).as("instance %d", i).isBetween(best * 4 / 5, best);
      assertThat(found)
          .allSatisfy(plan ->
              assertThat(plan.ships().getFirst().capital())
                  .isLessThanOrEqualTo(poor.startingCapital() * 100));
      List<RoutePlan> withoutLimit = search(market, rich, RouteObjective.MAX_PROFIT);
      bound += !withoutLimit.isEmpty() && best < withoutLimit.getFirst().profit() ? 1 : 0;
    }
    assertThat(bound).as("instances whose cash decides").isGreaterThan(INSTANCES / 4);
  }

  private static List<RoutePlan> search(
      RouteInstances.Market market, RouteShip ship, RouteObjective objective) {
    RouteQuery query = RouteInstances.query(List.of(ship), 2, false, objective);
    return new RouteSearch(query, market.snapshot(), market.legs(), EFFORT, () -> false)
        .run(_ -> {})
        .routes();
  }

  private static List<Long> profits(List<RoutePlan> plans) {
    return plans.stream().map(RoutePlan::profit).toList();
  }

  private static List<TwoStopReference.Trip> bestPerPair(
      List<TwoStopReference.Trip> trips, Comparator<TwoStopReference.Trip> worstFirst) {
    List<TwoStopReference.Trip> best = new ArrayList<>();
    Set<Set<UUID>> pairs = new HashSet<>();
    for (TwoStopReference.Trip trip : trips.stream().sorted(worstFirst.reversed()).toList()) {
      if (best.size() < EFFORT.answers() && pairs.add(Set.of(trip.from(), trip.to()))) {
        best.add(trip);
      }
    }
    return best;
  }
}
