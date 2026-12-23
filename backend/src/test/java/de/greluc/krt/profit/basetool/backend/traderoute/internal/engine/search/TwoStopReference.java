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

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.TradeSide;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Every trip from one terminal to another with its best cargo, worked out by plain arithmetic
 * beside the engine: one hold, one leg, the overheads of the test requests and automatic loading or
 * a dock.
 */
final class TwoStopReference {

  private static final int OVERHEAD = 300;
  private static final int DOCK = 300;
  private static final int AUTO_BASE = 120;
  private static final int[] BOXES = {32, 24, 16, 8, 4, 2, 1};
  private static final int[] BOX_SECONDS = {18, 15, 12, 8, 5, 3, 2};

  private TwoStopReference() {}

  /** A trip that earns something. */
  record Trip(UUID from, UUID to, long profit, double seconds) {

    double perHour() {
      return profit * 3600.0 / seconds;
    }
  }

  /** What one SCU of a commodity earns between two terminals, and how many SCU there are. */
  private record Deal(long price, long margin, int scu) {}

  /** Lists every trip with the most profitable cargo of a hold without a limit of its cash. */
  static List<Trip> fullHolds(RouteInstances.Market market, RouteShip ship) {
    return trips(market, ship, false);
  }

  /** Lists every trip with the part of that cargo that earns most per hour. */
  static List<Trip> fastMoney(RouteInstances.Market market, RouteShip ship) {
    return trips(market, ship, true);
  }

  private static List<Trip> trips(
      RouteInstances.Market market, RouteShip ship, boolean leaveBehind) {
    List<Trip> trips = new ArrayList<>();
    for (UUID from : market.terminalIds()) {
      for (UUID to : market.terminalIds()) {
        if (from.equals(to)) {
          continue;
        }
        RouteTerminal[] ends = {
          market.snapshot().terminals().get(from), market.snapshot().terminals().get(to)
        };
        List<Deal> cargo = fill(deals(market, from, to), ship.capacityScu());
        double travel =
            market.legs().seconds(from, to)
                + (ends[0].placeId().equals(ends[1].placeId()) ? OVERHEAD : 2 * OVERHEAD);
        Trip best = null;
        for (List<Deal> aboard : leaveBehind ? parts(cargo) : List.of(cargo)) {
          Trip trip = trip(from, to, aboard, travel, ends);
          if (trip.profit > 0 && (best == null || trip.perHour() > best.perHour())) {
            best = trip;
          }
        }
        if (best != null) {
          trips.add(best);
        }
      }
    }
    return trips;
  }

  /** Lists the cargo with every part of it that whole boxes of some size can be left with. */
  private static List<List<Deal>> parts(List<Deal> cargo) {
    List<List<Deal>> parts = List.of(List.of());
    for (Deal deal : cargo) {
      parts =
          parts.stream()
              .flatMap(part ->
                  amounts(deal.scu)
                      .mapToObj(scu -> new Deal(deal.price, deal.margin, scu))
                      .map(kept -> Stream.concat(part.stream(), Stream.of(kept)).toList()))
              .toList();
    }
    return parts;
  }

  private static IntStream amounts(int scu) {
    return IntStream.concat(IntStream.of(0, scu), Arrays.stream(BOXES).map(box -> scu - scu % box))
        .distinct();
  }

  private static Trip trip(
      UUID from, UUID to, List<Deal> cargo, double travel, RouteTerminal[] ends) {
    long profit = cargo.stream().mapToLong(deal -> deal.margin * deal.scu).sum();
    return new Trip(from, to, profit, travel + job(cargo, ends[0]) + job(cargo, ends[1]));
  }

  private static double job(List<Deal> cargo, RouteTerminal terminal) {
    if (terminal.loadingModes().contains(LoadingMode.LOADING_DOCK)) {
      return DOCK;
    }
    double seconds = AUTO_BASE;
    for (Deal deal : cargo) {
      int left = deal.scu;
      for (int box = 0; box < BOXES.length; box++) {
        while (BOXES[box] <= terminal.maxContainerScu() && left >= BOXES[box]) {
          left -= BOXES[box];
          seconds += BOX_SECONDS[box];
        }
      }
    }
    return seconds;
  }

  /** Fills a hold with the best margin first, which is optimal for one leg. */
  private static List<Deal> fill(List<Deal> deals, int hold) {
    List<Deal> cargo = new ArrayList<>();
    int left = hold;
    for (Deal deal : deals) {
      int scu = Math.min(left, deal.scu);
      if (scu > 0) {
        cargo.add(new Deal(deal.price, deal.margin, scu));
        left -= scu;
      }
    }
    return cargo;
  }

  private static List<Deal> deals(RouteInstances.Market market, UUID from, UUID to) {
    List<Deal> deals = new ArrayList<>();
    for (RouteOffer purchase : market.snapshot().offers()) {
      for (RouteOffer sale : market.snapshot().offers()) {
        if (purchase.side() == TradeSide.PURCHASE
            && sale.side() == TradeSide.SALE
            && purchase.terminalId().equals(from)
            && sale.terminalId().equals(to)
            && purchase.commodityId().equals(sale.commodityId())
            && sale.price() > purchase.price()) {
          int demand = sale.scu() == null ? Integer.MAX_VALUE : sale.scu();
          deals.add(
              new Deal(
                  purchase.price(),
                  sale.price() - purchase.price(),
                  Math.min(purchase.scu(), demand)));
        }
      }
    }
    deals.sort(Comparator.comparingLong(Deal::margin).reversed());
    return deals;
  }

  /** Finds the most a small hold with limited cash earns on one trip, by trying every cargo. */
  static long bestWithCash(RouteInstances.Market market, RouteShip ship) {
    long best = 0;
    for (UUID from : market.terminalIds()) {
      for (UUID to : market.terminalIds()) {
        if (!from.equals(to)) {
          best =
              Math.max(
                  best,
                  bestCargo(
                      deals(market, from, to),
                      0,
                      ship.capacityScu(),
                      ship.startingCapital() * 100));
        }
      }
    }
    return best;
  }

  private static long bestCargo(List<Deal> deals, int next, int hold, long cash) {
    if (next == deals.size()) {
      return 0;
    }
    Deal deal = deals.get(next);
    long best = 0;
    for (int scu = 0; scu <= Math.min(hold, deal.scu) && scu * deal.price <= cash; scu++) {
      best =
          Math.max(
              best,
              scu * deal.margin + bestCargo(deals, next + 1, hold - scu, cash - scu * deal.price));
    }
    return best;
  }
}
