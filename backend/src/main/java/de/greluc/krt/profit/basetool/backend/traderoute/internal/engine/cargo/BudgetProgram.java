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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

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

  private final CargoChoice choice;
  private final List<TradePath> paths;
  private final List<CargoHold> holds;

  /** What the settled cargo leaves free; the solution is booked into it. */
  private final CargoLedger ledger;

  private final int unavoidableExcess;

  /**
   * Sets the program up.
   *
   * @param choice what it decides
   */
  BudgetProgram(@NotNull CargoChoice choice) {
    this.choice = choice;
    this.paths = choice.paths();
    this.holds = choice.holds();
    this.ledger = new CargoLedger(choice);
    this.unavoidableExcess = choice.overLimit() ? minimumExcess() : 0;
  }

  /** Minimises excess kinds across future departures before optimising profit. */
  private int minimumExcess() {
    LinearProgram program = amounts(0, false, null);
    Terms excess = new Terms(holds.size() * choice.stops());
    limitMix(program, null, excess, true);
    if (excess.count == 0) {
      return 0;
    }
    double[] plan = program.maximise();
    return Math.toIntExact(
        Math.round(
            Arrays.stream(excess.variables, 0, excess.count).mapToDouble(i -> plan[i]).sum()));
  }

  /**
   * Solves the program.
   *
   * @return the plan of each ship in the order of the holds
   */
  @NotNull
  List<CargoPlan> solve() {
    double[] best = relaxed();
    if (holds.size() == 1) {
      return book(best, ledger);
    }
    double[] balanced = fair(best);
    List<CargoPlan> plans = book(balanced, ledger);
    // Rounding can leave a free SCU on a ship that has no slot for the remaining commodity.
    if (holds.stream().anyMatch(hold -> hold.maxDistinctCommodities() > 0)
        && needsRounding(balanced, best.length)) {
      List<CargoPlan> original = book(best, new CargoLedger(choice));
      if (profit(original) > profit(plans)) {
        return original;
      }
    }
    return plans;
  }

  private static long profit(@NotNull List<CargoPlan> plans) {
    return plans.stream().mapToLong(CargoPlan::profit).sum();
  }

  private static boolean needsRounding(double @NotNull [] amounts, int quantities) {
    for (int i = 0; i < quantities; i++) {
      if (Math.abs(amounts[i] - Math.rint(amounts[i])) > SOLVER_ERROR) {
        return true;
      }
    }
    return false;
  }

  @NotNull
  private List<CargoPlan> book(double @NotNull [] amounts, @NotNull CargoLedger allocation) {
    bookAboard(amounts, allocation);
    for (int path = choice.firstOpenPath(); path < paths.size(); path++) {
      for (int ship = 0; ship < holds.size(); ship++) {
        allocation.book(ship, path, (int) Math.floor(amounts[variable(ship, path)] + SOLVER_ERROR));
      }
    }
    fill(allocation);
    return IntStream.range(0, holds.size()).mapToObj(allocation::planOf).toList();
  }

  /**
   * Books the sales of what is aboard so that no SCU is lost: counted from the last buyer on, the
   * amounts are rounded down, and what that leaves is sold at the buyer before.
   */
  private void bookAboard(double @NotNull [] amounts, @NotNull CargoLedger allocation) {
    for (CargoChoice.Aboard aboard : choice.aboard()) {
      for (int ship = 0; ship < holds.size(); ship++) {
        double wanted = 0;
        int sold = 0;
        for (int path = aboard.endPath() - 1; path >= aboard.firstPath(); path--) {
          wanted += amounts[variable(ship, path)];
          int whole = (int) Math.floor(wanted + SOLVER_ERROR);
          sold += allocation.book(ship, path, whole - sold);
        }
      }
    }
  }

  /** Books what the rounding left free; a booking can bring in the cash another one lacked. */
  private void fill(@NotNull CargoLedger allocation) {
    int[] mostProfitableFirst =
        IntStream.range(choice.firstOpenPath(), paths.size())
            .boxed()
            .sorted(
                Comparator.comparingLong((Integer path) -> choice.worth(paths.get(path)))
                    .reversed()
                    .thenComparing(Function.identity()))
            .mapToInt(Integer::intValue)
            .toArray();
    int booked;
    do {
      booked = 0;
      for (int path : mostProfitableFirst) {
        for (int ship = 0; ship < holds.size(); ship++) {
          booked += allocation.book(ship, path, holds.get(ship).scu());
        }
      }
    } while (booked > 0);
  }

  /** Keeps all settled lots and assigns every selected SCU to exactly one ship. */
  @NotNull
  Optional<List<CargoPlan>> distribute(long @NotNull [] requested) {
    LinearProgram program = amounts(1, true, null);
    for (int path = 0; path < paths.size(); path++) {
      Terms total = new Terms(holds.size());
      for (int ship = 0; ship < holds.size(); ship++) {
        int index = variable(ship, path);
        program.whole(index);
        total.add(index, 1);
      }
      total.limit = (double) requested[path];
      total.addTo(program);
    }
    double[] amounts = program.maximise();
    for (int path = 0; path < paths.size(); path++) {
      long remaining = requested[path];
      for (int ship = 0; ship < holds.size(); ship++) {
        remaining -=
            ledger.book(ship, path, Math.toIntExact(Math.round(amounts[variable(ship, path)])));
      }
      if (remaining != 0) {
        return Optional.empty();
      }
    }
    return Optional.of(IntStream.range(0, holds.size()).mapToObj(ledger::planOf).toList());
  }

  private int variable(int ship, int path) {
    return ship * paths.size() + path;
  }

  /** Returns the optimum in fractions of an SCU. */
  double @NotNull [] relaxed() {
    double[] solution = amounts(1, false, null).maximise();
    if (!fits(solution)) {
      solution = amounts(1, true, null).maximise();
    }
    int quantities = holds.size() * paths.size();
    return solution.length == quantities ? solution : Arrays.copyOf(solution, quantities);
  }

  private boolean fits(double @NotNull [] amounts) {
    for (int ship = 0; ship < holds.size(); ship++) {
      CargoHold hold = holds.get(ship);
      if (hold.maxDistinctCommodities() == 0) {
        continue;
      }
      CargoKinds aboard = new CargoKinds(hold, choice.stops() - 1);
      for (CargoLot lot : choice.settled().get(ship).lots()) {
        aboard.load(lot.commodity(), lot.buyStop(), lot.sellStop());
      }
      for (int index = 0; index < paths.size(); index++) {
        if (amounts[variable(ship, index)] > SOLVER_ERROR) {
          TradePath path = paths.get(index);
          if (!aboard.allows(
              path.commodity(),
              Math.max(choice.openFrom(), path.buyStop()),
              Math.min(choice.departures(), path.sellStop()))) {
            return false;
          }
          aboard.load(path.commodity(), path.buyStop(), path.sellStop());
        }
      }
    }
    return true;
  }

  /**
   * Divides the best total by the capacity of the ships, each as close to its share as its cash
   * allows (REQ-TRADE-038). Without any hold there is nothing to divide.
   *
   * @param best the optimum whose total profit is kept
   * @return the amounts, followed by what each ship misses of its share
   */
  private double @NotNull [] fair(double @NotNull [] best) {
    double capacity = holds.stream().mapToDouble(CargoHold::scu).sum();
    if (capacity == 0) {
      return best;
    }
    double total = 0;
    for (int variable = 0; variable < best.length; variable++) {
      total += best[variable] * choice.worth(paths.get(variable % paths.size())) / MONEY_UNIT;
    }
    double[] balanced = divide(total, capacity, best, false);
    return fits(balanced) ? balanced : divide(total, capacity, best, true);
  }

  private double @NotNull [] divide(
      double total, double capacity, double @NotNull [] best, boolean limitKinds) {
    LinearProgram program = amounts(0, limitKinds, limitKinds ? best : null);
    double settled = profit(choice.settled()) / MONEY_UNIT;
    Terms everyone = new Terms(best.length);
    for (int ship = 0; ship < holds.size(); ship++) {
      double share =
          (total + settled) * holds.get(ship).scu() / capacity
              - choice.settled().get(ship).profit() / MONEY_UNIT;
      Terms own = new Terms(paths.size() + 1);
      double missing = share;
      for (int path = 0; path < paths.size(); path++) {
        double loss = -choice.worth(paths.get(path)) / MONEY_UNIT;
        missing += best[variable(ship, path)] * loss;
        own.add(variable(ship, path), loss);
        everyone.add(variable(ship, path), loss);
      }
      int deficit = program.variable(-1, Math.max(0, share + greatestLoss(ship)));
      own.add(deficit, -1);
      if (limitKinds) {
        program.startAt(deficit, Math.max(0, missing));
      }
      own.limit = -share;
      own.addTo(program);
    }
    everyone.limit = -total + Math.abs(total) * TOTAL_SLACK;
    everyone.addTo(program);
    return program.maximise();
  }

  /** Bounds what a ship can lose on the cargo aboard, which it sells at any price. */
  private double greatestLoss(int ship) {
    return choice.aboard().stream()
        .mapToDouble(aboard ->
            aboard.scu().get(ship)
                * paths.subList(aboard.firstPath(), aboard.endPath()).stream()
                    .mapToLong(path -> Math.max(0, -choice.worth(path)))
                    .max()
                    .orElse(0)
                / MONEY_UNIT)
        .sum();
  }

  private int mostAvailable(int ship, int index) {
    TradePath path = paths.get(index);
    return Math.min(
        choice.most().get(ship).get(index),
        Math.min(ledger.stockLeft(path), ledger.demandLeft(path)));
  }

  /**
   * Sets up the amount of every path on every ship with all their limits.
   *
   * @param profitWeight how much the profit counts for the objective
   * @param limitKinds whether to constrain the mix of commodities on each leg
   * @param seed a feasible plan from the first pass when dividing the best total
   */
  @NotNull
  private LinearProgram amounts(double profitWeight, boolean limitKinds, double @Nullable [] seed) {
    LinearProgram program = new LinearProgram();
    for (int ship = 0; ship < holds.size(); ship++) {
      for (int index = 0; index < paths.size(); index++) {
        TradePath path = paths.get(index);
        program.variable(
            profitWeight * choice.worth(path) / MONEY_UNIT, mostAvailable(ship, index));
      }
    }
    if (seed != null) {
      for (int i = 0; i < seed.length; i++) {
        program.startAt(i, seed[i]);
      }
    }
    limitShared(program, TradePath::purchase, ledger::stockLeft);
    limitShared(program, TradePath::sale, ledger::demandLeft);
    for (int ship = 0; ship < holds.size(); ship++) {
      for (CargoChoice.Aboard aboard : choice.aboard()) {
        sellAll(program, ship, aboard);
      }
      for (int stop = 0; stop < choice.stops() - 1; stop++) {
        limitHold(program, ship, stop);
        limitCash(program, ship, stop);
      }
    }
    if (limitKinds) {
      Terms excess = unavoidableExcess > 0 ? new Terms(holds.size() * choice.stops()) : null;
      limitMix(program, seed, excess, false);
      if (excess != null) {
        excess.limit = unavoidableExcess;
        excess.addTo(program);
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

  /** Makes a ship sell all of what it has aboard: no more than that, and no less. */
  private void sellAll(
      @NotNull LinearProgram program, int ship, @NotNull CargoChoice.Aboard aboard) {
    if (aboard.whole()) {
      for (int path = aboard.firstPath(); path < aboard.endPath(); path++) {
        program.whole(variable(ship, path));
      }
    }
    for (int sign = 1; sign >= -1; sign -= 2) {
      Terms terms = new Terms(aboard.endPath() - aboard.firstPath());
      for (int path = aboard.firstPath(); path < aboard.endPath(); path++) {
        terms.add(variable(ship, path), sign);
      }
      terms.limit = (double) sign * aboard.scu().get(ship);
      terms.addTo(program);
    }
  }

  /** The fixed prefix ends at the first landing where the ships can sell. */
  private void limitMix(
      @NotNull LinearProgram program,
      double @Nullable [] seed,
      @Nullable Terms excess,
      boolean minimise) {
    for (int ship = 0; ship < holds.size(); ship++) {
      if (holds.get(ship).maxDistinctCommodities() > 0) {
        for (int leg = choice.openFrom(); leg < choice.departures(); leg++) {
          limitCommodities(program, ship, leg, seed, excess, minimise);
        }
      }
    }
  }

  /** Limits what a ship carries on the leg that starts at a stop. */
  private void limitCommodities(
      @NotNull LinearProgram program,
      int ship,
      int leg,
      double @Nullable [] seed,
      @Nullable Terms excess,
      boolean minimise) {
    CargoKinds aboard = ledger.kinds(ship);
    Map<Integer, List<Integer>> byCommodity = new LinkedHashMap<>();
    int end = minimise ? choice.firstOpenPath() : paths.size();
    for (int index = 0; index < end; index++) {
      TradePath path = paths.get(index);
      if (path.buyStop() <= leg
          && leg < path.sellStop()
          && choice.most().get(ship).get(index) > 0
          && !aboard.contains(leg, path.commodity())) {
        byCommodity.computeIfAbsent(path.commodity(), _ -> new ArrayList<>()).add(index);
      }
    }
    int slots = aboard.remaining(leg);
    if (byCommodity.size() <= slots) {
      return;
    }
    Terms kinds = new Terms(byCommodity.size() + 1);
    int used = 0;
    for (List<Integer> group : byCommodity.values()) {
      Terms carried = new Terms(group.size() + 1);
      long total = 0;
      for (int index : group) {
        carried.add(variable(ship, index), 1);
        total += mostAvailable(ship, index);
      }
      if (slots > 0 || excess != null) {
        int present = program.indicator();
        if (seed != null) {
          int selected =
              group.stream().anyMatch(index -> seed[variable(ship, index)] > SOLVER_ERROR) ? 1 : 0;
          program.startAt(present, selected);
          used += selected;
        }
        carried.add(present, -Math.toIntExact(Math.min(ledger.freeScu(ship, leg), total)));
        kinds.add(present, 1);
      }
      carried.addTo(program);
    }
    if (excess != null) {
      int extra = program.variable(minimise ? -1 : 0, byCommodity.size() - slots);
      if (seed != null) {
        program.startAt(extra, Math.max(0, used - slots));
      }
      kinds.add(extra, -1);
      excess.add(extra, 1);
    }
    if (slots > 0 || excess != null) {
      kinds.limit = slots;
      kinds.addTo(program);
    }
  }

  private void limitHold(@NotNull LinearProgram program, int ship, int stop) {
    Terms terms = new Terms(paths.size());
    for (int path = 0; path < paths.size(); path++) {
      if (paths.get(path).buyStop() <= stop && stop < paths.get(path).sellStop()) {
        terms.add(variable(ship, path), 1);
      }
    }
    terms.limit = ledger.freeScu(ship, stop);
    terms.addTo(program);
  }

  /** Limits what a ship paid up to and at a stop to its cash and what it sold by then. */
  private void limitCash(@NotNull LinearProgram program, int ship, int stop) {
    if (holds.get(ship).capital() == null) {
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
    terms.limit = ledger.cashAfter(ship, stop) / MONEY_UNIT;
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
