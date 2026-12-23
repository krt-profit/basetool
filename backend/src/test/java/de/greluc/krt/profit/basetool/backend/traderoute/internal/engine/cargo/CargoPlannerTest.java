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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.StopOffers.Purchase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.StopOffers.Sale;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

/** The cargo plan of one ship against independent optima (REQ-TRADE-022, REQ-TRADE-034). */
class CargoPlannerTest {

  private static final int SMALL_INSTANCES = 1_500;
  private static final int LARGE_INSTANCES = 150;

  private static final int ORE = 0;
  private static final int GAS = 1;

  private final CargoPlanner planner = new CargoPlanner();

  @Test
  void theHoldTakesTheBestMarginFirstAndFillsUpWithTheNext() {
    List<StopOffers> stops =
        List.of(
            stop(List.of(new Purchase(ORE, 100, 6), new Purchase(GAS, 50, 100)), List.of()),
            stop(List.of(), List.of(new Sale(ORE, 180, 100), new Sale(GAS, 90, 100))));

    CargoPlan plan = planner.plan(stops, new CargoHold(10, null));

    assertThat(plan.lots())
        .containsExactlyInAnyOrder(
            new CargoLot(ORE, 0, 1, 6, 100, 180), new CargoLot(GAS, 0, 1, 4, 50, 90));
    assertThat(plan.profit()).isEqualTo(6 * 80 + 4 * 40);
  }

  @Test
  void cargoStaysAboardAcrossStopsThatDoNotTakeIt() {
    List<StopOffers> stops =
        List.of(
            stop(List.of(new Purchase(ORE, 100, 9)), List.of()),
            stop(List.of(new Purchase(GAS, 10, 9)), List.of()),
            stop(List.of(), List.of(new Sale(ORE, 300, 9), new Sale(GAS, 20, 9))));

    assertThat(planner.plan(stops, new CargoHold(9, null)).lots())
        .containsExactly(new CargoLot(ORE, 0, 2, 9, 100, 300));
  }

  @Test
  void aSaleWithoutReportedDemandIsLimitedByTheHoldAlone() {
    List<StopOffers> stops =
        List.of(
            stop(List.of(new Purchase(ORE, 100, 900)), List.of()),
            stop(List.of(), List.of(new Sale(ORE, 300, StopOffers.UNKNOWN_DEMAND))));

    assertThat(planner.plan(stops, new CargoHold(700, null)).lots())
        .containsExactly(new CargoLot(ORE, 0, 1, 700, 100, 300));
  }

  @Test
  void aPurchaseAnEarlierSalePaysForIsPlanned() {
    List<StopOffers> stops =
        List.of(
            stop(List.of(new Purchase(ORE, 100, 1)), List.of()),
            stop(List.of(new Purchase(GAS, 150, 1)), List.of(new Sale(ORE, 160, 1))),
            stop(List.of(), List.of(new Sale(GAS, 400, 1))));

    CargoPlan plan = planner.plan(stops, new CargoHold(1, 100L));

    assertThat(plan.profit()).isEqualTo(60 + 250);
    assertThat(plan.peakOutlay()).isEqualTo(100);
  }

  @Test
  void aPurchaseOnlyALaterSaleCouldPayForIsNotPlanned() {
    List<StopOffers> stops =
        List.of(
            stop(List.of(new Purchase(GAS, 150, 1), new Purchase(ORE, 100, 1)), List.of()),
            stop(List.of(), List.of(new Sale(ORE, 160, 1))),
            stop(List.of(), List.of(new Sale(GAS, 400, 1))));

    assertThat(planner.plan(stops, new CargoHold(2, 100L)).lots())
        .containsExactly(new CargoLot(ORE, 0, 1, 1, 100, 160));
  }

  @Test
  void withoutAnythingToEarnTheShipStaysEmpty() {
    List<StopOffers> stops =
        List.of(
            stop(List.of(new Purchase(ORE, 100, 5)), List.of()),
            stop(List.of(), List.of(new Sale(ORE, 100, 5))));

    assertThat(planner.plan(stops, new CargoHold(10, null))).isEqualTo(CargoPlan.EMPTY);
  }

  @Test
  void withoutABindingCapitalThePlanIsTheEnumeratedOptimum() {
    SplittableRandom random = new SplittableRandom(4198);
    for (int i = 0; i < SMALL_INSTANCES; i++) {
      List<StopOffers> stops = CargoInstances.small(random);
      CargoHold hold = new CargoHold(random.nextInt(1, 6), null);

      CargoPlan plan = planner.plan(stops, hold);

      CargoInstances.assertPossible(plan, stops, hold);
      assertThat(plan.profit())
          .as("instance %d", i)
          .isEqualTo(CargoEnumeration.bestProfit(stops, hold))
          .isEqualTo(planner.planWithoutBudget(stops, hold.scu()).profit());
    }
  }

  @Test
  void withACapitalThePlanIsPossibleAndNeverAboveTheEnumeratedOptimum() {
    SplittableRandom random = new SplittableRandom(22);
    int bound = 0;
    int optimal = 0;
    for (int i = 0; i < SMALL_INSTANCES; i++) {
      List<StopOffers> stops = CargoInstances.small(random);
      CargoHold hold = new CargoHold(random.nextInt(1, 6), random.nextLong(0, 60));

      CargoPlan plan = planner.plan(stops, hold);

      CargoInstances.assertPossible(plan, stops, hold);
      long best = CargoEnumeration.bestProfit(stops, hold);
      assertThat(plan.profit()).as("instance %d", i).isLessThanOrEqualTo(best);
      bound += best < planner.planWithoutBudget(stops, hold.scu()).profit() ? 1 : 0;
      optimal += best == plan.profit() ? 1 : 0;
    }
    assertThat(bound).as("instances whose capital binds").isGreaterThan(SMALL_INSTANCES / 8);
    assertThat(optimal).as("instances planned to the optimum").isGreaterThan(SMALL_INSTANCES / 2);
  }

  @Test
  void onRealisticSizesThePlanIsTheLinearProgramsOptimum() {
    SplittableRandom random = new SplittableRandom(34);
    for (int i = 0; i < LARGE_INSTANCES; i++) {
      List<StopOffers> stops = CargoInstances.large(random);
      CargoHold hold = new CargoHold(random.nextInt(8, 4_608), null);

      CargoPlan plan = planner.plan(stops, hold);

      CargoInstances.assertPossible(plan, stops, hold);
      CargoOptimum optimum = CargoOptimum.of(stops, List.of(hold));
      assertThat((double) plan.profit())
          .as("instance %d", i)
          .isCloseTo(optimum.profit(), within(optimum.solverError()));
    }
  }

  @Test
  void withACapitalThePlanMissesTheOptimumByNoMoreThanItsRoundingCosts() {
    SplittableRandom random = new SplittableRandom(35);
    for (int i = 0; i < LARGE_INSTANCES; i++) {
      List<StopOffers> stops = CargoInstances.large(random);
      CargoHold hold = new CargoHold(random.nextInt(8, 4_608), random.nextLong(100, 500_000_000));

      CargoPlan plan = planner.plan(stops, hold);

      CargoInstances.assertPossible(plan, stops, hold);
      CargoOptimum optimum = CargoOptimum.of(stops, List.of(hold));
      double error = optimum.solverError();
      assertThat((double) plan.profit())
          .as("instance %d", i)
          .isBetween(optimum.profit() - optimum.roundingLoss() - error, optimum.profit() + error);
    }
  }

  @Test
  void aPathRoundedDownCanLeaveAWholeOneUnpaid() {
    List<StopOffers> stops =
        List.of(
            stop(List.of(new Purchase(ORE, 100, 100)), List.of()),
            stop(List.of(new Purchase(GAS, 1_153, 1)), List.of(new Sale(ORE, 110, 100))),
            stop(List.of(), List.of(new Sale(GAS, 5_000, 1))));
    CargoHold hold = new CargoHold(100, 1_050L);

    CargoPlan plan = planner.plan(stops, hold);

    CargoOptimum optimum = CargoOptimum.of(stops, List.of(hold));
    assertThat(optimum.profit()).isCloseTo(3_847 + 105, within(0.01));
    assertThat(plan.profit()).isEqualTo(100);
    assertThat(optimum.roundingLoss()).isGreaterThanOrEqualTo(optimum.profit() - plan.profit());
  }

  @Test
  void theSameStopsGiveTheSamePlanWhateverWasPlannedBefore() {
    List<StopOffers> stops = CargoInstances.large(new SplittableRandom(7));
    CargoHold hold = new CargoHold(500, 90_000_000L);
    CargoPlan first = new CargoPlanner().plan(stops, hold);

    planner.plan(CargoInstances.large(new SplittableRandom(8)), hold);

    assertThat(planner.plan(stops, hold)).isEqualTo(first);
  }

  private static StopOffers stop(List<Purchase> purchases, List<Sale> sales) {
    return new StopOffers(purchases, sales);
  }
}
