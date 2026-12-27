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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * The most profitable cargo of one hold along a fixed stop order without a budget, as a min-cost
 * flow (REQ-TRADE-034).
 *
 * <p>Every SCU of the hold is a unit that flows from the first stop to the last, empty or carrying
 * one commodity: buying takes an empty unit aboard a leg, selling empties it. Units are sent along
 * the most profitable path that is left, until no path earns anything; whole capacities make every
 * amount whole. An instance keeps its arrays between plans and serves one thread.
 */
final class HoldFlow {

  private static final long UNREACHED = Long.MIN_VALUE;

  /** Marks an arc taken against its direction, which gives units back. */
  private static final byte BACK = 4;

  private static final byte BUY = 0;
  private static final byte KEEP = 1;
  private static final byte SELL = 2;
  private static final byte PASS = 3;

  /** The path walk stands at a stop with an empty unit, not on a leg with a loaded one. */
  private static final int EMPTY = -1;

  /** Maps a commodity to its row in the arrays below, or to -1. */
  private int[] rowOf = new int[0];

  private long[] cheapest = new long[0];

  private int legs;
  private int rows;
  private int[] commodityOf = new int[0];

  /** Indexed by leg and row: what is bought at the leg's first stop and sold at its last. */
  private long[] purchasePrice = new long[0];

  private int[] stock = new int[0];
  private int[] bought = new int[0];
  private long[] salePrice = new long[0];
  private int[] demand = new int[0];
  private int[] sold = new int[0];

  /** What stays aboard from a leg to the next one, indexed like the prices. */
  private int[] kept = new int[0];

  /** Empty units per leg. */
  private int[] passed = new int[0];

  private long[] emptyValue = new long[0];
  private byte[] emptyArc = new byte[0];
  private int[] emptyRow = new int[0];
  private long[] loadedValue = new long[0];
  private byte[] loadedArc = new byte[0];

  /** The arcs of the best path, last one first, and the cell or leg of each. */
  private byte[] stepArc = new byte[0];

  private int[] stepAt = new int[0];
  private int steps;

  private boolean improved;

  /**
   * Finds the best cargo.
   *
   * @param stops what each stop trades, in flying order
   * @param hold the SCU the hold carries
   * @return the profit in hundredths of an aUEC, never negative
   */
  long solve(@NotNull List<StopOffers> stops, int hold) {
    prepare(stops);
    long profit = 0;
    int left = rows == 0 ? 0 : hold;
    while (left > 0) {
      findBestPath();
      long gain = emptyValue[legs];
      if (gain <= 0) {
        break;
      }
      tracePath();
      int units = widthOfPath(left);
      send(units);
      profit += gain * units;
      left -= units;
    }
    return profit;
  }

  /**
   * Adds up what the last solution has spent after each stop: its purchases so far less its sales.
   *
   * @param stops the stops of that solution, with the prices to add up
   * @param spent takes the result, one entry per stop
   */
  void addUpSpending(@NotNull List<StopOffers> stops, double @NotNull [] spent) {
    double sum = 0;
    for (int stop = 0; stop <= legs; stop++) {
      StopOffers offers = stops.get(stop);
      for (int i = 0; stop > 0 && i < offers.saleCount(); i++) {
        int row = rowOf[offers.soldCommodity(i)];
        sum -= row < 0 ? 0 : (double) sold[(stop - 1) * rows + row] * offers.salePrice(i);
      }
      for (int i = 0; stop < legs && i < offers.purchaseCount(); i++) {
        int row = rowOf[offers.boughtCommodity(i)];
        sum += row < 0 ? 0 : (double) bought[stop * rows + row] * offers.purchasePrice(i);
      }
      spent[stop] = sum;
    }
  }

  /**
   * Reads the cargo of the last solution: a commodity's first purchase is its first sale.
   *
   * @return what is bought where and sold where, by commodity and then by stop
   */
  @NotNull
  List<CargoLot> lots() {
    List<CargoLot> lots = new ArrayList<>();
    for (int row = 0; row < rows; row++) {
      addLots(row, lots);
    }
    return lots;
  }

  private void addLots(int row, @NotNull List<CargoLot> lots) {
    Deque<Integer> buyingLegs = new ArrayDeque<>();
    int[] aboard = new int[legs];
    for (int leg = 0; leg < legs; leg++) {
      int at = leg * rows + row;
      if (bought[at] > 0) {
        buyingLegs.add(leg);
        aboard[leg] = bought[at];
      }
      int leaving = sold[at];
      while (leaving > 0) {
        int from = buyingLegs.element();
        int scu = Math.min(leaving, aboard[from]);
        lots.add(
            new CargoLot(
                commodityOf[row],
                from,
                leg + 1,
                scu,
                purchasePrice[from * rows + row],
                salePrice[at]));
        aboard[from] -= scu;
        leaving -= scu;
        if (aboard[from] == 0) {
          buyingLegs.remove();
        }
      }
    }
  }

  /** Lays out the arcs of every commodity that some stop sells cheaper than a later one buys it. */
  private void prepare(@NotNull List<StopOffers> stops) {
    legs = stops.size() - 1;
    rows = 0;
    int commodities = stops.stream().mapToInt(StopOffers::commodityBound).max().orElse(0);
    if (rowOf.length < commodities) {
      rowOf = new int[commodities];
      cheapest = new long[commodities];
      commodityOf = new int[commodities];
    }
    Arrays.fill(rowOf, -1);
    Arrays.fill(cheapest, Long.MAX_VALUE);
    for (StopOffers stop : stops) {
      for (int i = 0; i < stop.saleCount(); i++) {
        int commodity = stop.soldCommodity(i);
        if (rowOf[commodity] < 0 && cheapest[commodity] < stop.salePrice(i)) {
          commodityOf[rows] = commodity;
          rowOf[commodity] = rows++;
        }
      }
      for (int i = 0; i < stop.purchaseCount(); i++) {
        int commodity = stop.boughtCommodity(i);
        cheapest[commodity] = Math.min(cheapest[commodity], stop.purchasePrice(i));
      }
    }
    clear();
    for (int leg = 0; leg < legs; leg++) {
      StopOffers first = stops.get(leg);
      for (int i = 0; i < first.purchaseCount(); i++) {
        int row = rowOf[first.boughtCommodity(i)];
        if (row >= 0) {
          purchasePrice[leg * rows + row] = first.purchasePrice(i);
          stock[leg * rows + row] = first.stock(i);
        }
      }
      StopOffers last = stops.get(leg + 1);
      for (int i = 0; i < last.saleCount(); i++) {
        int row = rowOf[last.soldCommodity(i)];
        if (row >= 0) {
          salePrice[leg * rows + row] = last.salePrice(i);
          demand[leg * rows + row] = last.demand(i);
        }
      }
    }
  }

  private void clear() {
    int cells = legs * rows;
    if (stock.length < cells) {
      purchasePrice = new long[cells];
      stock = new int[cells];
      bought = new int[cells];
      salePrice = new long[cells];
      demand = new int[cells];
      sold = new int[cells];
      kept = new int[cells];
      loadedValue = new long[cells];
      loadedArc = new byte[cells];
    } else {
      Arrays.fill(stock, 0, cells, 0);
      Arrays.fill(bought, 0, cells, 0);
      Arrays.fill(demand, 0, cells, 0);
      Arrays.fill(sold, 0, cells, 0);
      Arrays.fill(kept, 0, cells, 0);
    }
    int nodes = cells + legs + 1;
    if (stepArc.length < nodes) {
      stepArc = new byte[nodes];
      stepAt = new int[nodes];
    }
    if (passed.length < legs) {
      passed = new int[legs];
      emptyValue = new long[legs + 1];
      emptyArc = new byte[legs + 1];
      emptyRow = new int[legs + 1];
    } else {
      Arrays.fill(passed, 0, legs, 0);
    }
  }

  /** Finds the best path of one more unit by sweeping along the legs and back until it settles. */
  private void findBestPath() {
    Arrays.fill(emptyValue, 0, legs + 1, UNREACHED);
    Arrays.fill(loadedValue, 0, legs * rows, UNREACHED);
    emptyValue[0] = 0;
    do {
      improved = false;
      for (int leg = 0; leg < legs; leg++) {
        relaxForward(leg);
      }
      for (int leg = legs - 1; leg >= 0; leg--) {
        relaxBackward(leg);
      }
    } while (improved);
  }

  private void relaxForward(int leg) {
    long empty = emptyValue[leg];
    for (int row = 0; row < rows; row++) {
      int at = leg * rows + row;
      if (empty != UNREACHED && bought[at] < stock[at]) {
        reachLoaded(at, empty - purchasePrice[at], BUY);
      }
      long loaded = loadedValue[at];
      if (loaded == UNREACHED) {
        continue;
      }
      if (leg + 1 < legs) {
        reachLoaded(at + rows, loaded, KEEP);
      }
      if (sold[at] < demand[at]) {
        reachEmpty(leg + 1, loaded + salePrice[at], SELL, row);
      }
    }
    if (empty != UNREACHED) {
      reachEmpty(leg + 1, empty, PASS, 0);
    }
  }

  private void relaxBackward(int leg) {
    long next = emptyValue[leg + 1];
    if (next != UNREACHED && passed[leg] > 0) {
      reachEmpty(leg, next, (byte) (PASS | BACK), 0);
    }
    for (int row = 0; row < rows; row++) {
      int at = leg * rows + row;
      if (next != UNREACHED && sold[at] > 0) {
        reachLoaded(at, next - salePrice[at], (byte) (SELL | BACK));
      }
      if (leg + 1 < legs && kept[at] > 0 && loadedValue[at + rows] != UNREACHED) {
        reachLoaded(at, loadedValue[at + rows], (byte) (KEEP | BACK));
      }
      if (bought[at] > 0 && loadedValue[at] != UNREACHED) {
        reachEmpty(leg, loadedValue[at] + purchasePrice[at], (byte) (BUY | BACK), row);
      }
    }
  }

  private void reachLoaded(int at, long value, byte arc) {
    if (value > loadedValue[at]) {
      loadedValue[at] = value;
      loadedArc[at] = arc;
      improved = true;
    }
  }

  private void reachEmpty(int stop, long value, byte arc, int row) {
    if (value > emptyValue[stop]) {
      emptyValue[stop] = value;
      emptyArc[stop] = arc;
      emptyRow[stop] = row;
      improved = true;
    }
  }

  /** Reads the arcs of the best path from the last stop back to the first. */
  private void tracePath() {
    steps = 0;
    int stop = legs;
    int cell = EMPTY;
    while (stop > 0 || cell != EMPTY) {
      if (cell == EMPTY) {
        byte arc = emptyArc[stop];
        switch (arc) {
          case PASS -> step(arc, --stop);
          case PASS | BACK -> step(arc, stop++);
          default -> {
            int leg = arc == SELL ? stop - 1 : stop;
            cell = leg * rows + emptyRow[stop];
            step(arc, cell);
          }
        }
      } else {
        byte arc = loadedArc[cell];
        switch (arc) {
          case KEEP -> {
            cell -= rows;
            step(arc, cell);
          }
          case KEEP | BACK -> {
            step(arc, cell);
            cell += rows;
          }
          default -> {
            step(arc, cell);
            stop = arc == BUY ? cell / rows : cell / rows + 1;
            cell = EMPTY;
          }
        }
      }
    }
  }

  private void step(byte arc, int at) {
    stepArc[steps] = arc;
    stepAt[steps++] = at;
  }

  private int widthOfPath(int left) {
    int width = left;
    for (int i = 0; i < steps; i++) {
      width = Math.min(width, roomOf(stepArc[i], stepAt[i]));
    }
    return width;
  }

  private int roomOf(byte arc, int at) {
    return switch (arc) {
      case BUY -> stock[at] - bought[at];
      case SELL -> demand[at] - sold[at];
      case KEEP, PASS -> Integer.MAX_VALUE;
      default -> flowOf(arc)[at];
    };
  }

  private void send(int units) {
    for (int i = 0; i < steps; i++) {
      flowOf(stepArc[i])[stepAt[i]] += (stepArc[i] & BACK) == 0 ? units : -units;
    }
  }

  private int @NotNull [] flowOf(byte arc) {
    return switch (arc & ~BACK) {
      case BUY -> bought;
      case KEEP -> kept;
      case SELL -> sold;
      default -> passed;
    };
  }
}
