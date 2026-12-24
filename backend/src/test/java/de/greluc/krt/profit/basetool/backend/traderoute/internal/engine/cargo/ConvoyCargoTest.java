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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

/** The cargo of several ships that share stock and demand but no cash (REQ-TRADE-038). */
class ConvoyCargoTest {

  private static final int INSTANCES = 120;

  private final CargoPlanner planner = new CargoPlanner();

  @Test
  void aCommonHoldDividesAmongTheShipsWithoutALoss() {
    SplittableRandom random = new SplittableRandom(38);
    for (int i = 0; i < INSTANCES; i++) {
      List<StopOffers> stops = CargoInstances.large(random);
      List<CargoHold> holds = ships(random, false);
      CargoPlan pooled = planner.planWithoutBudget(stops, PooledCargo.pool(holds).scu());

      List<CargoPlan> plans = PooledCargo.divide(pooled, holds);

      CargoInstances.assertPossible(plans, stops, holds);
      assertThat(profit(plans)).as("instance %d", i).isEqualTo(pooled.profit());
    }
  }

  @Test
  void aDividedHoldGivesEachShipAboutItsShareOfTheProfit() {
    SplittableRandom random = new SplittableRandom(39);
    for (int i = 0; i < INSTANCES; i++) {
      List<StopOffers> stops = CargoInstances.large(random);
      List<CargoHold> holds = ships(random, false);
      CargoPlan pooled = planner.planWithoutBudget(stops, PooledCargo.pool(holds).scu());

      List<CargoPlan> plans = PooledCargo.divide(pooled, holds);

      for (int ship = 0; ship < holds.size(); ship++) {
        double share =
            (double) pooled.profit() * holds.get(ship).scu() / PooledCargo.pool(holds).scu();
        assertThat((double) plans.get(ship).profit())
            .as("instance %d, ship %d", i, ship)
            .isCloseTo(share, within(0.05 * pooled.profit() + 1));
      }
    }
  }

  @Test
  void withLimitedCashEveryShipPaysForItselfAndTogetherTheyReachTheOptimum() {
    SplittableRandom random = new SplittableRandom(40);
    for (int i = 0; i < INSTANCES; i++) {
      List<StopOffers> stops = CargoInstances.large(random);
      List<CargoHold> holds = ships(random, true);

      List<CargoPlan> plans = planner.planWithinBudgets(stops, holds);

      CargoInstances.assertPossible(plans, stops, holds);
      CargoOptimum optimum = CargoOptimum.of(stops, holds);
      assertThat((double) profit(plans))
          .as("instance %d", i)
          .isBetween(
              optimum.profit() * 0.98 - optimum.roundingLoss() * holds.size(),
              optimum.profit() + optimum.solverError());
    }
  }

  @Test
  void aConvoyWithoutAnyHoldAndWithLimitedCashCarriesNothing() {
    List<StopOffers> stops = CargoInstances.large(new SplittableRandom(43));
    CargoHold none = new CargoHold(0, 1_000_00L);

    assertThat(planner.planWithinBudgets(stops, List.of(none, none)))
        .containsExactly(CargoPlan.EMPTY, CargoPlan.EMPTY);
  }

  @Test
  void noConvoyEarnsMoreThanItsCommonPurse() {
    SplittableRandom random = new SplittableRandom(41);
    for (int i = 0; i < INSTANCES; i++) {
      List<StopOffers> stops = CargoInstances.large(random);
      List<CargoHold> holds = ships(random, true);

      CargoOptimum pooled = CargoOptimum.of(stops, List.of(PooledCargo.pool(holds)));

      assertThat((double) profit(planner.planWithinBudgets(stops, holds)))
          .as("instance %d", i)
          .isLessThanOrEqualTo(pooled.profit() + pooled.solverError());
    }
  }

  @Test
  void equalShipsWithEnoughCashEarnTheSame() {
    List<StopOffers> stops =
        List.of(
            new StopOffers(List.of(new StopOffers.Purchase(0, 100, 90)), List.of()),
            new StopOffers(List.of(), List.of(new StopOffers.Sale(0, 200, 90))));
    CargoHold rich = new CargoHold(50, 1_000_000L);

    assertThat(planner.planWithinBudgets(stops, List.of(rich, rich, rich)))
        .extracting(CargoPlan::profit)
        .containsExactly(3_000L, 3_000L, 3_000L);
  }

  private static long profit(List<CargoPlan> plans) {
    return plans.stream().mapToLong(CargoPlan::profit).sum();
  }

  private static List<CargoHold> ships(SplittableRandom random, boolean limited) {
    List<CargoHold> holds = new ArrayList<>();
    int ships = random.nextInt(2, 5);
    for (int ship = 0; ship < ships; ship++) {
      holds.add(
          new CargoHold(
              random.nextInt(8, 1_200), limited ? random.nextLong(100, 300_000_000) : null));
    }
    return holds;
  }
}
