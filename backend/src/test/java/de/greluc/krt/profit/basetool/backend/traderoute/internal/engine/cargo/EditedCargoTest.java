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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The cargo of an edited route: kept, held, added to (REQ-TRADE-044, REQ-TRADE-057). */
class EditedCargoTest {

  private static final int INSTANCES = 200;
  private static final StopOffers NOTHING = new StopOffers(List.of(), List.of());

  private final CargoPlanner planner = new CargoPlanner();

  @Test
  void aPlanThatStillWorksIsKeptToTheLastScu() {
    forRandomPlans(
        57,
        (stops, holds, plans) ->
            assertThat(sorted(planner.keep(stops, holds, plans))).isEqualTo(sorted(plans)));
  }

  @Test
  void aKeptPlanShrinksToWhatIsLeftAndGainsNothingNew() {
    SplittableRandom random = new SplittableRandom(58);
    forRandomPlans(
        58,
        (stops, holds, plans) -> {
          List<StopOffers> scarcer = halved(stops);
          List<CargoHold> smaller =
              holds.stream()
                  .map(hold -> new CargoHold(random.nextInt(1, hold.scu() + 1), hold.capital()))
                  .toList();

          List<CargoPlan> kept = planner.keep(scarcer, smaller, plans);

          CargoInstances.assertPossible(kept, scarcer, smaller);
          for (int ship = 0; ship < plans.size(); ship++) {
            Map<String, Integer> wanted = byTrade(plans.get(ship));
            byTrade(kept.get(ship))
                .forEach((trade, scu) ->
                    assertThat(scu).isLessThanOrEqualTo(wanted.getOrDefault(trade, 0)));
          }
        });
  }

  @Test
  void aKeptTradeStaysEvenWhenItNoLongerEarnsAnything() {
    List<StopOffers> stops = List.of(buys(0, 100, 50), sells(0, 90, 50));
    CargoPlan wanted = new CargoPlan(List.of(new CargoLot(0, 0, 1, 40, 80, 120)));

    assertThat(planner.keep(stops, List.of(new CargoHold(50, null)), List.of(wanted)))
        .containsExactly(new CargoPlan(List.of(new CargoLot(0, 0, 1, 40, 100, 90))));
  }

  @Test
  void aTradeAStopNoLongerOffersIsNotKept() {
    CargoPlan wanted = new CargoPlan(List.of(new CargoLot(0, 0, 1, 40, 80, 120)));

    assertThat(
            planner.keep(
                List.of(buys(0, 100, 50), NOTHING),
                List.of(new CargoHold(50, null)),
                List.of(wanted)))
        .containsExactly(CargoPlan.EMPTY);
  }

  @Test
  void whatIsBoughtBeforeTheOpenStopsStaysAndIsSoldInFull() {
    SplittableRandom random = new SplittableRandom(59);
    forRandomPlans(
        59,
        (stops, holds, plans) -> {
          int openFrom = random.nextInt(stops.size());
          HeldCargo held = HeldCargo.before(openFrom, plans);

          List<CargoPlan> planned = planner.planBeyond(stops, holds, held);

          CargoInstances.assertPossible(planned, stops, holds);
          for (int ship = 0; ship < plans.size(); ship++) {
            assertThat(heldPart(planned.get(ship), openFrom))
                .isEqualTo(heldPart(plans.get(ship), openFrom));
          }
          double rounding = CargoOptimum.of(stops, holds).roundingLoss() * holds.size();
          assertThat((double) profit(planned))
              .isGreaterThanOrEqualTo(0.98 * profit(plans) - rounding);
        });
  }

  @Test
  void cargoAboardIsSoldEvenWhenItsRoomWouldEarnMore() {
    List<StopOffers> stops =
        List.of(
            buys(0, 100, 50),
            new StopOffers(List.of(new StopOffers.Purchase(1, 100, 50)), List.of()),
            new StopOffers(
                List.of(),
                List.of(new StopOffers.Sale(0, 101, 50), new StopOffers.Sale(1, 900, 50))));
    CargoLot aboard = new CargoLot(0, 0, 2, 30, 100, 101);

    List<CargoPlan> planned =
        planner.planBeyond(
            stops,
            List.of(new CargoHold(50, null)),
            HeldCargo.before(1, List.of(new CargoPlan(List.of(aboard)))));

    assertThat(planned)
        .containsExactly(new CargoPlan(List.of(aboard, new CargoLot(1, 1, 2, 20, 100, 900))));
  }

  @Test
  void cargoAboardMovesToTheBetterBuyer() {
    List<StopOffers> stops = List.of(buys(0, 100, 50), sells(0, 150, 50), sells(0, 400, 10));
    CargoPlan plan = new CargoPlan(List.of(new CargoLot(0, 0, 1, 50, 100, 150)));

    assertThat(
            planner.planBeyond(
                stops, List.of(new CargoHold(50, 5_000L)), HeldCargo.before(1, List.of(plan))))
        .containsExactly(
            new CargoPlan(
                List.of(new CargoLot(0, 0, 1, 40, 100, 150), new CargoLot(0, 0, 2, 10, 100, 400))));
  }

  @Test
  void everyAlternativeFitsOnItsOwnAndNotOneScuMore() {
    SplittableRandom random = new SplittableRandom(60);
    forRandomPlans(
        60,
        (stops, holds, plans) -> {
          int stop = random.nextInt(stops.size() - 1);
          List<CargoPlan> freed =
              planner.keep(
                  stops,
                  holds,
                  plans.stream().map(plan -> withoutPurchasesAt(plan, stop)).toList());

          for (CargoLot more : planner.alternatives(stops, holds, freed, stop, () -> false)) {
            List<CargoPlan> with = planner.add(stops, holds, freed, List.of(more)).orElseThrow();

            CargoInstances.assertPossible(with, stops, holds);
            assertThat(profit(with)).isEqualTo(profit(freed) + more.profit());
            for (int ship = 0; ship < plans.size(); ship++) {
              assertThat(with.get(ship).lots()).containsAll(freed.get(ship).lots());
            }
            assertThat(planner.add(stops, holds, freed, List.of(oneMore(more)))).isEmpty();
          }
        });
  }

  @Test
  void aTradeNobodyOffersIsNotAdded() {
    List<StopOffers> stops = List.of(buys(0, 100, 50), sells(1, 150, 50));

    assertThat(
            planner.add(
                stops,
                List.of(new CargoHold(50, null)),
                List.of(CargoPlan.EMPTY),
                List.of(new CargoLot(0, 0, 1, 1, 100, 150))))
        .isEmpty();
  }

  private void forRandomPlans(long seed, Check check) {
    SplittableRandom random = new SplittableRandom(seed);
    for (int i = 0; i < INSTANCES; i++) {
      List<StopOffers> stops = CargoInstances.large(random);
      List<CargoHold> holds = new ArrayList<>();
      int ships = random.nextInt(1, 4);
      boolean limited = random.nextInt(3) > 0;
      for (int ship = 0; ship < ships; ship++) {
        holds.add(
            new CargoHold(
                random.nextInt(8, 1_200), limited ? random.nextLong(100, 300_000_000) : null));
      }
      check.on(stops, holds, planner.planWithinBudgets(stops, holds));
    }
  }

  private static StopOffers buys(int commodity, long price, int stock) {
    return new StopOffers(List.of(new StopOffers.Purchase(commodity, price, stock)), List.of());
  }

  private static StopOffers sells(int commodity, long price, int demand) {
    return new StopOffers(List.of(), List.of(new StopOffers.Sale(commodity, price, demand)));
  }

  private static List<StopOffers> halved(List<StopOffers> stops) {
    return stops.stream()
        .map(stop ->
            new StopOffers(
                IntStream.range(0, stop.purchaseCount())
                    .mapToObj(i ->
                        new StopOffers.Purchase(
                            stop.boughtCommodity(i), stop.purchasePrice(i), stop.stock(i) / 2))
                    .toList(),
                IntStream.range(0, stop.saleCount())
                    .mapToObj(i ->
                        new StopOffers.Sale(
                            stop.soldCommodity(i), stop.salePrice(i), stop.demand(i) / 2))
                    .toList()))
        .toList();
  }

  private static CargoLot oneMore(CargoLot lot) {
    return new CargoLot(
        lot.commodity(),
        lot.buyStop(),
        lot.sellStop(),
        lot.scu() + 1,
        lot.purchasePrice(),
        lot.salePrice());
  }

  private static CargoPlan withoutPurchasesAt(CargoPlan plan, int stop) {
    return new CargoPlan(plan.lots().stream().filter(lot -> lot.buyStop() != stop).toList());
  }

  /** What a ship buys before a stop, and where it sells what it sells before it. */
  private static Map<String, Integer> heldPart(CargoPlan plan, int openFrom) {
    return plan.lots().stream()
        .filter(lot -> lot.buyStop() < openFrom)
        .collect(
            Collectors.toMap(
                lot ->
                    lot.commodity()
                        + "@"
                        + lot.buyStop()
                        + (lot.sellStop() < openFrom ? ">" + lot.sellStop() : ""),
                CargoLot::scu,
                Integer::sum));
  }

  private static Map<String, Integer> byTrade(CargoPlan plan) {
    return plan.lots().stream()
        .collect(
            Collectors.toMap(
                lot -> lot.commodity() + "@" + lot.buyStop() + ">" + lot.sellStop(),
                CargoLot::scu,
                Integer::sum));
  }

  private static List<Map<String, Integer>> sorted(List<CargoPlan> plans) {
    return plans.stream().map(EditedCargoTest::byTrade).toList();
  }

  private static long profit(List<CargoPlan> plans) {
    return plans.stream().mapToLong(CargoPlan::profit).sum();
  }

  /** What holds for a random route with its plan. */
  private interface Check {

    void on(List<StopOffers> stops, List<CargoHold> holds, List<CargoPlan> plans);
  }
}
