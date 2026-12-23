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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoHold;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoLot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlan;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The cargo of a route as amounts by ship and trade, with what it earns and how long it takes. A
 * {@link Cut} can be weighed before it is made. Serves one thread.
 */
final class CargoAboard {

  /** Marks a ship that neither loads nor unloads at a landing. */
  private static final double IDLE = -1;

  private final RouteClock clock;
  private final StopOrder order;
  private final double travel;
  private final List<CargoHold> purses;
  private final List<Trade> trades;

  /** The box sizes by trade, listed when first asked for. */
  private final List<List<Integer>> boxSizes;

  /** The SCU by ship and trade. */
  private final int[][] scu;

  /** The SCU by ship and trade that no cut may leave behind. */
  private final int[][] held;

  private final Landing[] landings;

  /** The loading seconds by landing and ship, {@link #IDLE} without any. */
  private final double[][] loading;

  /** The longest loading by landing. */
  private final double[] handling;

  private long profit;
  private double seconds;

  /** What the ships beyond the first add to the duration. */
  private double surcharge;

  /**
   * Takes the cargo aboard.
   *
   * @param clock the times
   * @param order the stops
   * @param plans the cargo of each ship
   * @param travel the seconds no cargo changes
   * @param purses the hold and cash of each ship, or the common one of all ships
   */
  CargoAboard(
      @NotNull RouteClock clock,
      @NotNull StopOrder order,
      @NotNull List<CargoPlan> plans,
      double travel,
      @NotNull List<CargoHold> purses) {
    this.clock = clock;
    this.order = order;
    this.travel = travel;
    this.purses = purses;
    this.trades =
        plans.stream().flatMap(plan -> plan.lots().stream()).map(Trade::of).distinct().toList();
    this.boxSizes = new ArrayList<>(Collections.nCopies(trades.size(), List.of()));
    this.scu = new int[plans.size()][trades.size()];
    this.held = new int[plans.size()][trades.size()];
    addUp(plans, scu);
    this.landings =
        IntStream.range(0, clock.landings(order))
            .mapToObj(landing -> new Landing(trades, landing))
            .toArray(Landing[]::new);
    this.loading = new double[landings.length][plans.size()];
    this.handling = new double[landings.length];
    settle();
  }

  private void addUp(@NotNull List<CargoPlan> plans, int @NotNull [] @NotNull [] amounts) {
    for (int ship = 0; ship < plans.size(); ship++) {
      for (CargoLot lot : plans.get(ship).lots()) {
        amounts[ship][trades.indexOf(Trade.of(lot))] += lot.scu();
      }
    }
  }

  /**
   * Keeps some of the cargo aboard whatever a cut says.
   *
   * @param plans the part of each ship's cargo that stays
   * @return this cargo
   */
  @NotNull
  CargoAboard holding(@NotNull List<CargoPlan> plans) {
    addUp(plans, held);
    return this;
  }

  /** Works out profit and time of what is aboard. */
  private void settle() {
    profit = 0;
    for (int[] amounts : scu) {
      for (int trade = 0; trade < amounts.length; trade++) {
        profit += amounts[trade] * trades.get(trade).margin();
      }
    }
    seconds = travel;
    for (int landing = 0; landing < landings.length; landing++) {
      handling[landing] = 0;
      for (int ship = 0; ship < scu.length; ship++) {
        loading[landing][ship] = loadingSeconds(landing, ship, loading[landing]);
        handling[landing] = Math.max(handling[landing], loading[landing][ship]);
      }
      seconds += handling[landing];
    }
    surcharge = clock.surchargeSeconds(order, scu.length, this::shipsAt);
    seconds += surcharge;
  }

  long profit() {
    return profit;
  }

  double seconds() {
    return seconds;
  }

  int ships() {
    return scu.length;
  }

  int landings() {
    return landings.length;
  }

  int trades() {
    return trades.size();
  }

  /** Returns the most a ship carries of a trade. */
  int most(int trade) {
    int most = 0;
    for (int[] amounts : scu) {
      most = Math.max(most, amounts[trade]);
    }
    return most;
  }

  /** Returns the box sizes a trade is loaded and unloaded in, the largest first. */
  @NotNull
  @Unmodifiable
  List<Integer> boxSizes(int trade) {
    if (boxSizes.get(trade).isEmpty()) {
      boxSizes.set(
          trade, clock.boxSizes(order, trades.get(trade).buyStop(), trades.get(trade).sellStop()));
    }
    return boxSizes.get(trade);
  }

  /** Leaves a trade behind beyond an amount per ship. */
  @NotNull
  Cut reduce(int trade, int most) {
    return new Cut(Cut.EVERY_SHIP, new int[] {trade}, most);
  }

  /**
   * Leaves behind what is loaded at a landing.
   *
   * @param landing the landing
   * @param ship the ship or {@link Cut#EVERY_SHIP}
   */
  @NotNull
  Cut withoutLoading(int landing, int ship) {
    return new Cut(ship, landings[landing].loaded.trades, 0);
  }

  /**
   * Leaves behind what is unloaded at a landing.
   *
   * @param landing the landing
   * @param ship the ship or {@link Cut#EVERY_SHIP}
   */
  @NotNull
  Cut withoutUnloading(int landing, int ship) {
    return new Cut(ship, landings[landing].unloaded.trades, 0);
  }

  /** Whether another ship before this one carries the same and loads it the same way. */
  boolean repeatsEarlier(int ship) {
    for (int other = 0; other < ship; other++) {
      if (clock.loadAlike(other, ship) && Arrays.equals(scu[other], scu[ship])) {
        return true;
      }
    }
    return false;
  }

  /** Returns what the cargo earns after a cut. */
  long profitAfter(@NotNull Cut cut) {
    long left = profit;
    for (int ship = cut.firstShip(); ship < cut.endShip(scu.length); ship++) {
      for (int trade : cut.trades) {
        left -=
            (scu[ship][trade] - cut.leaves(ship, trade, scu[ship][trade], held[ship][trade]))
                * trades.get(trade).margin();
      }
    }
    return left;
  }

  /** Returns a duration no cut of these trades and ships goes below. */
  double leastSecondsAfter(@NotNull Cut cut) {
    double least = travel;
    double saved = 0;
    for (int landing = 0; landing < landings.length; landing++) {
      if (isTouched(landing, cut)) {
        least += longestOfOthers(landing, cut);
        saved += leavingShips(landing, cut) * clock.surchargePerShip(order, landing);
      } else {
        least += handling[landing];
      }
    }
    return least + Math.max(0, surcharge - saved);
  }

  /** Returns how many ships beyond the first a cut can free of a landing at most. */
  private int leavingShips(int landing, @NotNull Cut cut) {
    int beyondFirst = Math.max(0, shipsAt(landing) - 1);
    return cut.ship == Cut.EVERY_SHIP ? beyondFirst : Math.min(1, beyondFirst);
  }

  private double longestOfOthers(int landing, @NotNull Cut cut) {
    double longest = 0;
    if (cut.ship != Cut.EVERY_SHIP) {
      for (int ship = 0; ship < scu.length; ship++) {
        longest = ship == cut.ship ? longest : Math.max(longest, loading[landing][ship]);
      }
    }
    return longest;
  }

  private boolean isTouched(int landing, @NotNull Cut cut) {
    for (int trade : cut.trades) {
      if (trades.get(trade).buyStop() == landing || trades.get(trade).sellStop() == landing) {
        return true;
      }
    }
    return false;
  }

  /** Returns how long the route takes after a cut. */
  double secondsAfter(@NotNull Cut cut) {
    int[][] before = make(cut);
    double[][] trial = new double[landings.length][];
    double after = travel;
    for (int landing = 0; landing < landings.length; landing++) {
      if (!isTouched(landing, cut)) {
        trial[landing] = loading[landing];
        after += handling[landing];
        continue;
      }
      trial[landing] = loading[landing].clone();
      double longest = 0;
      for (int ship = 0; ship < scu.length; ship++) {
        if (cut.changes(ship, before[ship], held[ship])) {
          trial[landing][ship] = loadingSeconds(landing, ship, trial[landing]);
        }
        longest = Math.max(longest, trial[landing][ship]);
      }
      after += longest;
    }
    System.arraycopy(before, 0, scu, 0, scu.length);
    return after + clock.surchargeSeconds(order, scu.length, landing -> busyShips(trial[landing]));
  }

  /** Leaves the cargo of a cut behind. */
  void keep(@NotNull Cut cut) {
    make(cut);
    settle();
  }

  /** Replaces the amounts of the ships a cut changes and returns the rows before it. */
  private int @NotNull [] @NotNull [] make(@NotNull Cut cut) {
    int[][] before = scu.clone();
    for (int ship = cut.firstShip(); ship < cut.endShip(scu.length); ship++) {
      if (cut.changes(ship, scu[ship], held[ship])) {
        scu[ship] = scu[ship].clone();
        for (int trade : cut.trades) {
          scu[ship][trade] = cut.leaves(ship, trade, scu[ship][trade], held[ship][trade]);
        }
      }
    }
    return before;
  }

  /** Returns the cargo of each ship. */
  @NotNull
  @Unmodifiable
  List<CargoPlan> plans() {
    return Arrays.stream(scu).map(this::planOf).toList();
  }

  /**
   * Whether every purchase can still be paid after a cut. A ship sells at a stop before it buys
   * there (REQ-TRADE-022).
   */
  boolean paysAfter(@NotNull Cut cut) {
    int shipsPerPurse = scu.length / purses.size();
    for (int purse = 0; purse < purses.size(); purse++) {
      Long capital = purses.get(purse).capital();
      int first = purse * shipsPerPurse;
      if (capital != null
          && first < cut.endShip(scu.length)
          && first + shipsPerPurse > cut.firstShip()
          && !pays(capital, first, first + shipsPerPurse, cut)) {
        return false;
      }
    }
    return true;
  }

  private boolean pays(long capital, int firstShip, int endShip, @NotNull Cut cut) {
    long[] outlay = new long[landings.length];
    for (int ship = firstShip; ship < endShip; ship++) {
      for (int number = 0; number < trades.size(); number++) {
        Trade trade = trades.get(number);
        long amount = cut.leaves(ship, number, scu[ship][number], held[ship][number]);
        outlay[trade.buyStop()] += amount * trade.purchasePrice();
        outlay[trade.sellStop()] -= amount * trade.salePrice();
      }
    }
    long spent = 0;
    for (long change : outlay) {
      spent += change;
      if (spent > capital) {
        return false;
      }
    }
    return true;
  }

  @NotNull
  private CargoPlan planOf(int @NotNull [] amounts) {
    List<CargoLot> lots = new ArrayList<>();
    for (int trade = 0; trade < amounts.length; trade++) {
      if (amounts[trade] > 0) {
        lots.add(trades.get(trade).lot(amounts[trade]));
      }
    }
    return new CargoPlan(lots);
  }

  private int shipsAt(int landing) {
    return busyShips(loading[landing]);
  }

  private static int busyShips(double @NotNull [] loadingByShip) {
    int busy = 0;
    for (double loading : loadingByShip) {
      busy += loading == IDLE ? 0 : 1;
    }
    return busy;
  }

  /** Times a ship's cargo at a landing, given the times of the ships before it. */
  private double loadingSeconds(int landing, int ship, double @NotNull [] before) {
    Landing at = landings[landing];
    if (ship > 0 && clock.loadAlike(ship - 1, ship) && at.movesAlike(scu[ship - 1], scu[ship])) {
      return before[ship - 1];
    }
    boolean unloads = at.unloaded.addUp(scu[ship]);
    boolean loads = at.loaded.addUp(scu[ship]);
    if (!unloads && !loads) {
      return IDLE;
    }
    return clock.loadingSeconds(
        order,
        landing,
        ship,
        unloads ? at.unloaded.amounts : null,
        loads ? at.loaded.amounts : null);
  }

  /** Some cargo to leave behind. */
  @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
  static final class Cut {

    /** Stands for all ships. */
    static final int EVERY_SHIP = -1;

    /** The ship that leaves it, or {@link #EVERY_SHIP}. */
    private final int ship;

    /** The numbers of the trades. */
    private final int[] trades;

    /** What each ship keeps of each trade at most. */
    private final int most;

    /** Whether a ship with these amounts leaves something behind. */
    private boolean changes(int carrier, int @NotNull [] amounts, int @NotNull [] held) {
      if (ship == EVERY_SHIP || ship == carrier) {
        for (int trade : trades) {
          if (amounts[trade] > Math.max(most, held[trade])) {
            return true;
          }
        }
      }
      return false;
    }

    /** Returns how much of a trade a ship keeps, never less than it holds on to. */
    private int leaves(int carrier, int trade, int amount, int held) {
      if (ship == EVERY_SHIP || ship == carrier) {
        for (int cut : trades) {
          if (cut == trade) {
            return Math.min(amount, Math.max(most, held));
          }
        }
      }
      return amount;
    }

    private int firstShip() {
      return ship == EVERY_SHIP ? 0 : ship;
    }

    private int endShip(int ships) {
      return ship == EVERY_SHIP ? ships : ship + 1;
    }
  }

  /** What the ships of a convoy buy and sell together. */
  private record Trade(
      int commodity, int buyStop, int sellStop, long purchasePrice, long salePrice) {

    @NotNull
    private static Trade of(@NotNull CargoLot lot) {
      return new Trade(
          lot.commodity(), lot.buyStop(), lot.sellStop(), lot.purchasePrice(), lot.salePrice());
    }

    private long margin() {
      return salePrice - purchasePrice;
    }

    @NotNull
    private CargoLot lot(int scu) {
      return new CargoLot(commodity, buyStop, sellStop, scu, purchasePrice, salePrice);
    }
  }

  /** The two loading jobs of a landing. */
  private static final class Landing {

    private final Job unloaded;
    private final Job loaded;

    private Landing(@NotNull List<Trade> trades, int landing) {
      unloaded = new Job(trades, trade -> trade.sellStop() == landing);
      loaded = new Job(trades, trade -> trade.buyStop() == landing);
    }

    /** Whether two ships move the same here. */
    private boolean movesAlike(int @NotNull [] scu, int @NotNull [] other) {
      return unloaded.movesAlike(scu, other) && loaded.movesAlike(scu, other);
    }
  }

  /** The trades of one loading job; those of one commodity are packed together. */
  private static final class Job {

    private final int[] trades;

    /** The place of each trade's commodity among the amounts. */
    private final int[] commodity;

    /** What a ship moves of each commodity, filled anew for every question. */
    private final int[] amounts;

    private Job(@NotNull List<Trade> all, @NotNull Predicate<Trade> belongs) {
      trades =
          IntStream.range(0, all.size()).filter(trade -> belongs.test(all.get(trade))).toArray();
      int[] commodities =
          Arrays.stream(trades).map(trade -> all.get(trade).commodity()).distinct().toArray();
      commodity =
          Arrays.stream(trades)
              .map(trade ->
                  IntStream.range(0, commodities.length)
                      .filter(index -> commodities[index] == all.get(trade).commodity())
                      .findFirst()
                      .orElseThrow())
              .toArray();
      amounts = new int[commodities.length];
    }

    private boolean movesAlike(int @NotNull [] scu, int @NotNull [] other) {
      for (int trade : trades) {
        if (scu[trade] != other[trade]) {
          return false;
        }
      }
      return true;
    }

    /** Adds up a ship's amounts by commodity and tells whether there are any. */
    private boolean addUp(int @NotNull [] scu) {
      Arrays.fill(amounts, 0);
      int sum = 0;
      for (int index = 0; index < trades.length; index++) {
        amounts[commodity[index]] += scu[trades[index]];
        sum += scu[trades[index]];
      }
      return sum > 0;
    }
  }
}
