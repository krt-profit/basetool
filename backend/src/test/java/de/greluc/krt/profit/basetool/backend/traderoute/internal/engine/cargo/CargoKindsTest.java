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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.StopOffers.Purchase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.StopOffers.Sale;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Distinct commodities on each leg of each ship (REQ-TRADE-201). */
class CargoKindsTest {
  private final CargoPlanner planner = new CargoPlanner();

  @Test
  void aSaleReleasesTheSlotBeforeTheNextPurchase() {
    var stops =
        List.of(
            new StopOffers(List.of(new Purchase(0, 1, 2)), List.of()),
            new StopOffers(List.of(new Purchase(1, 2, 2)), List.of(new Sale(0, 3, 2))),
            new StopOffers(List.of(), List.of(new Sale(1, 5, 2))));
    var hold = new CargoHold(8, null).withMaxDistinctCommodities(1);

    assertThat(planner.plan(stops, hold).profit()).isEqualTo(10);
    assertThat(planner.plan(stops, hold.withCapital(2L)).profit()).isEqualTo(10);
  }

  @Test
  void repeatPurchasesCountOnceAndThroughCargoKeepsItsSlot() {
    var stops =
        List.of(
            new StopOffers(List.of(new Purchase(0, 1, 3)), List.of()),
            new StopOffers(List.of(new Purchase(0, 2, 2), new Purchase(1, 1, 1)), List.of()),
            new StopOffers(List.of(), List.of(new Sale(0, 5, 5), new Sale(1, 8, 1))));
    var hold = new CargoHold(10, null).withMaxDistinctCommodities(1);

    var plan = planner.plan(stops, hold);
    assertThat(plan.profit()).isEqualTo(18);
    assertThat(plan.lots()).extracting(CargoLot::commodity).containsExactly(0, 0);
    var kept = List.of(new CargoPlan(List.of(plan.lots().getFirst())));
    var alternatives = planner.alternatives(stops, List.of(hold), kept, 1, () -> false);
    assertThat(alternatives).extracting(CargoLot::commodity).containsExactly(0);
    assertThat(planner.add(stops, List.of(hold), kept, List.of(new CargoLot(1, 1, 2, 1, 1, 8))))
        .isEmpty();
    assertThat(
            planner
                .planBeyond(stops, List.of(hold), new HeldCargo(1, kept, true))
                .getFirst()
                .profit())
        .isEqualTo(18);
  }

  @Test
  void theBestCargoCanEarnMoreThanTheLargestUnitMargin() {
    var stops =
        List.of(
            new StopOffers(List.of(new Purchase(0, 1, 1), new Purchase(1, 2, 9)), List.of()),
            new StopOffers(List.of(), List.of(new Sale(0, 11, 1), new Sale(1, 6, 9))));
    var hold = new CargoHold(10, null).withMaxDistinctCommodities(1);
    assertThat(planner.plan(stops, hold).profit()).isEqualTo(36);
    assertThat(planner.plan(stops, hold.withCapital(8L)).profit()).isEqualTo(16);
    assertThat(planner.plan(stops, hold.withMaxDistinctCommodities(0)).profit()).isEqualTo(46);
  }

  @Test
  void onlyTheMostValuableThreeOfTenFitUnlessUnlimited() {
    var stops =
        List.of(
            new StopOffers(
                IntStream.range(0, 10).mapToObj(i -> new Purchase(i, 1, 1)).toList(), List.of()),
            new StopOffers(
                List.of(), IntStream.range(0, 10).mapToObj(i -> new Sale(i, 2 + i, 1)).toList()));
    var hold = new CargoHold(10, null);
    assertThat(planner.plan(stops, hold.withMaxDistinctCommodities(3)).profit()).isEqualTo(27);
    assertThat(planner.plan(stops, hold).profit()).isEqualTo(55);
    assertThat(planner.plan(stops, hold.withMaxDistinctCommodities(Integer.MAX_VALUE)).profit())
        .isEqualTo(55);
  }

  @Test
  void dividingTheProfitCannotLoseAWholeUnitToTheCommodityLimit() {
    var stops =
        List.of(
            new StopOffers(
                List.of(
                    new Purchase(0, 1, 5),
                    new Purchase(1, 1, 7),
                    new Purchase(2, 1, 4),
                    new Purchase(3, 1, 8)),
                List.of()),
            new StopOffers(
                List.of(),
                List.of(
                    new Sale(0, 3, 5), new Sale(1, 3, 7), new Sale(2, 2, 4), new Sale(3, 2, 8))));
    var ships =
        IntStream.of(3, 5, 7, 9)
            .mapToObj(scu -> new CargoHold(scu, null).withMaxDistinctCommodities(2))
            .toList();

    var plans = planner.planWithinBudgets(stops, ships);

    assertThat(plans).allSatisfy(plan -> assertThat(plan.lots()).hasSizeLessThanOrEqualTo(2));
    assertThat(plans.stream().mapToLong(CargoPlan::profit).sum()).isEqualTo(36);
  }

  @Test
  void eachShipCanChooseItsOwnCommodity() {
    var stops =
        List.of(
            new StopOffers(List.of(new Purchase(0, 1, 5), new Purchase(1, 1, 5)), List.of()),
            new StopOffers(List.of(), List.of(new Sale(0, 4, 5), new Sale(1, 3, 5))));
    var hold = new CargoHold(5, null).withMaxDistinctCommodities(1);
    var plans = planner.planWithinBudgets(stops, List.of(hold, hold));
    assertThat(plans).allSatisfy(plan -> assertThat(plan.lots()).hasSize(1));
    assertThat(plans.stream().mapToLong(CargoPlan::profit).sum()).isEqualTo(25);
    var unequal = planner.planWithinBudgets(stops, List.of(hold.withScu(9), hold.withScu(1)));
    assertThat(unequal.stream().mapToLong(CargoPlan::profit).sum()).isEqualTo(17);
  }

  @Test
  void selectedCargoCanBeSharedWithoutSplittingEveryLotAcrossAllShips() {
    var stops =
        List.of(
            new StopOffers(List.of(new Purchase(0, 1, 5), new Purchase(1, 1, 5)), List.of()),
            new StopOffers(List.of(), List.of(new Sale(0, 4, 5), new Sale(1, 3, 5))));
    var hold = new CargoHold(5, null).withMaxDistinctCommodities(1);
    var wanted = List.of(new CargoLot(0, 0, 1, 4, 1, 4), new CargoLot(1, 0, 1, 4, 1, 3));
    var plans =
        planner.add(stops, List.of(hold, hold), List.of(CargoPlan.EMPTY, CargoPlan.EMPTY), wanted);
    assertThat(plans.orElseThrow()).allSatisfy(plan -> assertThat(plan.lots()).hasSize(1));
    assertThat(plans.orElseThrow())
        .flatExtracting(CargoPlan::lots)
        .containsExactlyInAnyOrderElementsOf(wanted);
  }

  @Test
  void unsoldCargoKeepsItsSlot() {
    var stops =
        List.of(
            new StopOffers(List.of(new Purchase(0, 1, 3), new Purchase(1, 1, 4)), List.of()),
            new StopOffers(List.of(), List.of(new Sale(0, 2, 3), new Sale(1, 3, 4))));
    var hold = new CargoHold(10, null).withMaxDistinctCommodities(1).withRetained(Set.of(0));
    assertThat(planner.planWithinBudget(stops, hold).profit()).isEqualTo(3);
  }
}
