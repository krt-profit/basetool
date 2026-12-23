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

import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;

/**
 * The cargo of ships with limited cash as a linear program over ship and trade path (REQ-TRADE-022,
 * REQ-TRADE-034).
 *
 * <p>Its solution is rounded down to whole SCU per path. A sale that shrank can leave a later
 * purchase unpaid, so the amounts are booked in buying order, each as far as it fits; what stays
 * free is then filled by the paths that earn most.
 */
final class BudgetProgram {

  /** The share of the best total the fair division may miss, so that the solver finds one. */
  private static final double TOTAL_SLACK = 1e-9;

  /** A solution this close below a whole SCU counts as that SCU. */
  private static final double SOLVER_ERROR = 1e-6;

  /** Hundredths of an aUEC in the program's unit of money, which keeps its numbers near one. */
  private static final double MONEY_UNIT = 100_000;

  private final List<StopOffers> stops;
  private final List<TradePath> paths;
  private final List<CargoHold> holds;

  /**
   * Sets the program up.
   *
   * @param stops what each stop trades, in flying order
   * @param holds the ships
   */
  BudgetProgram(@NotNull List<StopOffers> stops, @NotNull List<CargoHold> holds) {
    this.stops = stops;
    this.paths = TradePath.along(stops);
    this.holds = holds;
  }

  /**
   * Solves the program.
   *
   * @return the plan of each ship in the order of the holds
   */
  @NotNull
  List<CargoPlan> solve() {
    double[] amounts = holds.size() == 1 ? relaxed() : fair(relaxed());
    CargoLedger ledger = new CargoLedger(paths, stops.size(), holds);
    for (int path = 0; path < paths.size(); path++) {
      for (int ship = 0; ship < holds.size(); ship++) {
        ledger.book(ship, path, (int) Math.floor(amounts[variable(ship, path)] + SOLVER_ERROR));
      }
    }
    fill(ledger);
    return IntStream.range(0, holds.size()).mapToObj(ledger::planOf).toList();
  }

  /** Books what the rounding left free; a booking can bring in the cash another one lacked. */
  private void fill(@NotNull CargoLedger ledger) {
    int[] mostProfitableFirst =
        IntStream.range(0, paths.size())
            .boxed()
            .sorted(
                Comparator.comparingLong((Integer path) -> paths.get(path).margin())
                    .reversed()
                    .thenComparing(Function.identity()))
            .mapToInt(Integer::intValue)
            .toArray();
    int booked;
    do {
      booked = 0;
      for (int path : mostProfitableFirst) {
        for (int ship = 0; ship < holds.size(); ship++) {
          booked += ledger.book(ship, path, holds.get(ship).scu());
        }
      }
    } while (booked > 0);
  }

  private int variable(int ship, int path) {
    return ship * paths.size() + path;
  }

  /** Returns the optimum in fractions of an SCU. */
  double @NotNull [] relaxed() {
    return amounts(1).maximise();
  }

  /**
   * Divides the best total by the capacity of the ships, each as close to its share as its cash
   * allows (REQ-TRADE-038).
   *
   * @param best the optimum whose total profit is kept
   * @return the amounts, followed by what each ship misses of its share
   */
  private double @NotNull [] fair(double @NotNull [] best) {
    double total = 0;
    for (int variable = 0; variable < best.length; variable++) {
      total += best[variable] * paths.get(variable % paths.size()).margin() / MONEY_UNIT;
    }
    LinearProgram program = amounts(0);
    double capacity = holds.stream().mapToDouble(CargoHold::scu).sum();
    Terms everyone = new Terms(best.length);
    for (int ship = 0; ship < holds.size(); ship++) {
      double share = total * holds.get(ship).scu() / capacity;
      Terms own = new Terms(paths.size() + 1);
      for (int path = 0; path < paths.size(); path++) {
        double loss = -paths.get(path).margin() / MONEY_UNIT;
        own.add(variable(ship, path), loss);
        everyone.add(variable(ship, path), loss);
      }
      own.add(program.variable(-1, share), -1);
      own.limit = -share;
      own.addTo(program);
    }
    everyone.limit = -total * (1 - TOTAL_SLACK);
    everyone.addTo(program);
    return program.maximise();
  }

  /**
   * Sets up the amount of every path on every ship with all their limits.
   *
   * @param profitWeight how much the profit counts for the objective
   */
  @NotNull
  private LinearProgram amounts(double profitWeight) {
    LinearProgram program = new LinearProgram();
    for (CargoHold hold : holds) {
      for (TradePath path : paths) {
        program.variable(
            profitWeight * path.margin() / MONEY_UNIT,
            Math.min(hold.scu(), Math.min(path.stock(), path.demand())));
      }
    }
    limitShared(program, TradePath::purchase, TradePath::stock);
    limitShared(program, TradePath::sale, TradePath::demand);
    for (int ship = 0; ship < holds.size(); ship++) {
      for (int stop = 0; stop < stops.size() - 1; stop++) {
        limitHold(program, ship, stop);
        limitCash(program, ship, stop);
      }
    }
    return program;
  }

  private void limitShared(
      @NotNull LinearProgram program,
      @NotNull Function<TradePath, TradePath.Side> side,
      @NotNull ToIntFunction<TradePath> amount) {
    Map<TradePath.Side, Terms> sharing = new LinkedHashMap<>();
    for (int path = 0; path < paths.size(); path++) {
      Terms terms =
          sharing.computeIfAbsent(
              side.apply(paths.get(path)), _ -> new Terms(holds.size() * paths.size()));
      for (int ship = 0; ship < holds.size(); ship++) {
        terms.add(variable(ship, path), 1);
      }
      terms.limit = amount.applyAsInt(paths.get(path));
    }
    sharing.values().forEach(terms -> terms.addTo(program));
  }

  /** Limits what a ship carries on the leg that starts at a stop. */
  private void limitHold(@NotNull LinearProgram program, int ship, int stop) {
    Terms terms = new Terms(paths.size());
    for (int path = 0; path < paths.size(); path++) {
      if (paths.get(path).buyStop() <= stop && stop < paths.get(path).sellStop()) {
        terms.add(variable(ship, path), 1);
      }
    }
    terms.limit = holds.get(ship).scu();
    terms.addTo(program);
  }

  /** Limits what a ship paid up to and at a stop to its cash and what it sold by then. */
  private void limitCash(@NotNull LinearProgram program, int ship, int stop) {
    Long capital = holds.get(ship).capital();
    if (capital == null) {
      return;
    }
    Terms terms = new Terms(paths.size());
    for (int index = 0; index < paths.size(); index++) {
      TradePath path = paths.get(index);
      if (path.buyStop() <= stop) {
        long outlay = path.sellStop() <= stop ? -path.margin() : path.purchasePrice();
        terms.add(variable(ship, index), outlay / MONEY_UNIT);
      }
    }
    terms.limit = capital / MONEY_UNIT;
    terms.addTo(program);
  }

  /** A weighted sum of variables under construction. */
  private static final class Terms {

    private final int[] variables;
    private final double[] factors;
    private int count;
    private double limit;

    private Terms(int capacity) {
      variables = new int[capacity];
      factors = new double[capacity];
    }

    private void add(int variable, double factor) {
      variables[count] = variable;
      factors[count++] = factor;
    }

    private void addTo(@NotNull LinearProgram program) {
      program.limit(limit, Arrays.copyOf(variables, count), Arrays.copyOf(factors, count));
    }
  }
}
