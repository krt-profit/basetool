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
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntFunction;

/** Random stop orders and the check that a plan could really be flown. */
final class CargoInstances {

  private CargoInstances() {}

  /** Two to four stops with up to three commodities in amounts small enough to enumerate. */
  static List<StopOffers> small(SplittableRandom random) {
    return stops(random, random.nextInt(2, 5), random.nextInt(1, 4), 4, 20);
  }

  /** Up to eleven stops with up to twenty commodities at the sizes of the real data. */
  static List<StopOffers> large(SplittableRandom random) {
    return stops(random, random.nextInt(2, 12), random.nextInt(2, 21), 3_000, 2_000_000);
  }

  private static List<StopOffers> stops(
      SplittableRandom random, int stops, int commodities, int maxScu, int maxPrice) {
    List<StopOffers> offers = new ArrayList<>();
    for (int stop = 0; stop < stops; stop++) {
      List<Purchase> purchases = new ArrayList<>();
      List<Sale> sales = new ArrayList<>();
      for (int commodity = 0; commodity < commodities; commodity++) {
        long price = random.nextLong(1, maxPrice);
        if (random.nextBoolean()) {
          purchases.add(new Purchase(commodity, price, random.nextInt(1, maxScu)));
        } else {
          boolean known = random.nextInt(4) > 0;
          sales.add(
              new Sale(
                  commodity,
                  price + random.nextLong(maxPrice),
                  known ? random.nextInt(1, maxScu) : StopOffers.UNKNOWN_DEMAND));
        }
      }
      offers.add(new StopOffers(purchases, sales));
    }
    return offers;
  }

  /** Replays a plan stop by stop and checks every price, stock, demand, the hold and the cash. */
  static void assertPossible(CargoPlan plan, List<StopOffers> stops, CargoHold hold) {
    assertPossible(List.of(plan), stops, List.of(hold));
  }

  /** The same for ships that share stock and demand. */
  static void assertPossible(List<CargoPlan> plans, List<StopOffers> stops, List<CargoHold> holds) {
    List<CargoLot> all = plans.stream().flatMap(plan -> plan.lots().stream()).toList();
    assertThat(all).allSatisfy(lot -> assertThat(lot.scu()).isPositive());
    assertThat(all).allSatisfy(lot -> assertThat(lot.sellStop()).isGreaterThan(lot.buyStop()));
    for (int stop = 0; stop < stops.size(); stop++) {
      assertTrades(all, stops.get(stop), stop);
    }
    for (int ship = 0; ship < plans.size(); ship++) {
      assertFlyable(plans.get(ship), stops.size(), holds.get(ship));
    }
  }

  private static void assertTrades(List<CargoLot> lots, StopOffers offers, int stop) {
    for (CargoLot lot : lots) {
      if (lot.buyStop() == stop) {
        int offer = indexOf(lot.commodity(), offers.purchaseCount(), offers::boughtCommodity);
        assertThat(lot.purchasePrice()).isEqualTo(offers.purchasePrice(offer));
        assertThat(sum(lots, other -> bought(other, lot))).isLessThanOrEqualTo(offers.stock(offer));
      }
      if (lot.sellStop() == stop) {
        int offer = indexOf(lot.commodity(), offers.saleCount(), offers::soldCommodity);
        assertThat(lot.salePrice()).isEqualTo(offers.salePrice(offer));
        assertThat(sum(lots, other -> sold(other, lot))).isLessThanOrEqualTo(offers.demand(offer));
      }
    }
  }

  private static void assertFlyable(CargoPlan plan, int stops, CargoHold hold) {
    long cash = hold.capital() == null ? 0 : hold.capital();
    int aboard = 0;
    for (int stop = 0; stop < stops; stop++) {
      for (CargoLot lot : plan.lots()) {
        if (lot.sellStop() == stop) {
          aboard -= lot.scu();
          cash += lot.scu() * lot.salePrice();
        }
      }
      for (CargoLot lot : plan.lots()) {
        if (lot.buyStop() == stop) {
          aboard += lot.scu();
          cash -= lot.scu() * lot.purchasePrice();
        }
      }
      assertThat(aboard).as("aboard after stop %d", stop).isBetween(0, hold.scu());
      if (hold.capital() != null) {
        assertThat(cash).as("cash after stop %d", stop).isNotNegative();
      }
    }
    assertThat(aboard).isZero();
  }

  private static int bought(CargoLot other, CargoLot lot) {
    boolean same = other.commodity() == lot.commodity() && other.buyStop() == lot.buyStop();
    return same ? other.scu() : 0;
  }

  private static int sold(CargoLot other, CargoLot lot) {
    boolean same = other.commodity() == lot.commodity() && other.sellStop() == lot.sellStop();
    return same ? other.scu() : 0;
  }

  private static int sum(List<CargoLot> lots, ToIntFunction<CargoLot> scu) {
    return lots.stream().mapToInt(scu).sum();
  }

  private static int indexOf(int commodity, int count, IntUnaryOperator at) {
    for (int i = 0; i < count; i++) {
      if (at.applyAsInt(i) == commodity) {
        return i;
      }
    }
    throw new AssertionError("commodity " + commodity + " is not traded there");
  }
}
