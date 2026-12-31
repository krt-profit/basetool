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

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Plans the most profitable cargo for a fixed stop order (REQ-TRADE-034, REQ-TRADE-035). Without a
 * binding capital the plan is optimal; with one it is the linear program's optimum brought to whole
 * SCU. An instance keeps its working memory between plans and serves one thread.
 */
public final class CargoPlanner {

  private static final int NONE = -1;

  private final HoldFlow flow = new HoldFlow();

  /**
   * Plans the cargo of a ship.
   *
   * @param stops what each stop trades, in flying order; at least two
   * @param hold the ship's hold and cash
   * @return the plan
   */
  @NotNull
  public CargoPlan plan(@NotNull List<StopOffers> stops, @NotNull CargoHold hold) {
    CargoPlan unlimited = planWithoutBudget(stops, hold.scu());
    return hold.pays(unlimited) && hold.fits(unlimited) ? unlimited : planWithinBudget(stops, hold);
  }

  /**
   * Plans the cargo of a hold as if money did not matter. No budget earns more.
   *
   * @param stops what each stop trades, in flying order; at least two
   * @param scu the SCU the hold carries
   * @return the plan
   */
  @NotNull
  public CargoPlan planWithoutBudget(@NotNull List<StopOffers> stops, int scu) {
    return flow.solve(stops, scu) == 0 ? CargoPlan.EMPTY : new CargoPlan(flow.lots());
  }

  /**
   * Returns what the plan of {@link #planWithoutBudget} earns without writing it down.
   *
   * @param stops what each stop trades, in flying order; at least two
   * @param scu the SCU the hold carries
   * @return the profit in hundredths of an aUEC
   */
  public long profitWithoutBudget(@NotNull List<StopOffers> stops, int scu) {
    return flow.solve(stops, scu);
  }

  /**
   * Adds up what the plan last made without a budget has spent after each stop.
   *
   * @param stops the stops of that plan, with the prices to add up
   * @param spent takes the hundredths of an aUEC, one entry per stop
   */
  public void addUpSpending(@NotNull List<StopOffers> stops, double @NotNull [] spent) {
    flow.addUpSpending(stops, spent);
  }

  /**
   * Plans the cargo of a ship whose cash decides what it can buy.
   *
   * @param stops what each stop trades, in flying order; at least two
   * @param hold the ship's hold and cash
   * @return the plan
   */
  @NotNull
  public CargoPlan planWithinBudget(@NotNull List<StopOffers> stops, @NotNull CargoHold hold) {
    return planWithinBudgets(stops, List.of(hold)).getFirst();
  }

  /**
   * Plans the cargo of a convoy, each ship from its own cash (REQ-TRADE-038).
   *
   * @param stops what each stop trades, in flying order; at least two
   * @param holds the hold and cash of each ship
   * @return the plan of each ship; together they earn the most, divided as fairly as that allows
   */
  @NotNull
  @Unmodifiable
  public List<CargoPlan> planWithinBudgets(
      @NotNull List<StopOffers> stops, @NotNull List<CargoHold> holds) {
    return new BudgetProgram(CargoChoice.free(stops, holds)).solve();
  }

  /**
   * Plans the cargo from a stop on while everything bought before stays as it is (REQ-TRADE-044).
   *
   * @param stops what each stop trades, in flying order; at least two
   * @param holds the hold and cash of each ship
   * @param held the cargo bought before, which the ships can carry, pay and sell as it was planned
   * @return the plan of each ship, the held cargo included
   */
  @NotNull
  @Unmodifiable
  public List<CargoPlan> planBeyond(
      @NotNull List<StopOffers> stops, @NotNull List<CargoHold> holds, @NotNull HeldCargo held) {
    if (IntStream.range(0, holds.size())
        .anyMatch(ship -> !holds.get(ship).fits(held.ships().get(ship)))) {
      return new BudgetProgram(CargoChoice.beyond(stops, holds, held.asPlanned())).solve();
    }
    List<CargoPlan> plans = new BudgetProgram(CargoChoice.beyond(stops, holds, held)).solve();
    return held.isSoldBy(plans)
        ? plans
        : new BudgetProgram(CargoChoice.beyond(stops, holds, held.asPlanned())).solve();
  }

  /**
   * Cuts plans to what the stops, the holds and the cash allow now, without a new trade
   * (REQ-TRADE-057).
   *
   * @param stops what each stop trades, in flying order; at least two
   * @param holds the hold and cash of each ship
   * @param wanted what each ship is to trade
   * @return as much of it as earns the most
   */
  @NotNull
  @Unmodifiable
  public List<CargoPlan> keep(
      @NotNull List<StopOffers> stops,
      @NotNull List<CargoHold> holds,
      @NotNull List<CargoPlan> wanted) {
    return keepBeyond(stops, holds, wanted, HeldCargo.before(0, wanted));
  }

  /**
   * Cuts what plans buy from a stop on to what the stops, the holds and the cash allow now, and
   * leaves everything bought before as it is.
   *
   * @param stops what each stop trades, in flying order; at least two
   * @param holds the hold and cash of each ship
   * @param wanted what each ship is to trade
   * @param held the cargo bought before, sold where it was to be
   * @return as much of it as earns the most, the held cargo included
   */
  @NotNull
  @Unmodifiable
  public List<CargoPlan> keepBeyond(
      @NotNull List<StopOffers> stops,
      @NotNull List<CargoHold> holds,
      @NotNull List<CargoPlan> wanted,
      @NotNull HeldCargo held) {
    return new BudgetProgram(CargoChoice.within(stops, holds, wanted, held)).solve();
  }

  /**
   * Lists what the ships could buy at a stop in addition to their plans (REQ-TRADE-060).
   *
   * @param stops what each stop trades, in flying order; at least two
   * @param holds the hold and cash of each ship
   * @param plans the cargo of each ship
   * @param stop the stop to buy at
   * @param stopped asked for every trade; once it says yes, the rest is left out
   * @return every trade that earns something, each as large as fits on its own, for all ships
   *     together
   */
  @NotNull
  @Unmodifiable
  public List<CargoLot> alternatives(
      @NotNull List<StopOffers> stops,
      @NotNull List<CargoHold> holds,
      @NotNull List<CargoPlan> plans,
      int stop,
      @NotNull BooleanSupplier stopped) {
    CargoChoice choice = CargoChoice.beside(stops, holds, plans);
    int room = PooledCargo.pool(holds).scu();
    return IntStream.range(0, choice.paths().size())
        .filter(path -> choice.paths().get(path).buyStop() == stop)
        .takeWhile(_ -> !stopped.getAsBoolean())
        .mapToObj(
            path -> choice.paths().get(path).lot(new CargoLedger(choice).bookForAll(path, room)))
        .filter(lot -> lot.scu() > 0)
        .toList();
  }

  /**
   * Adds trades to plans that stay as they are.
   *
   * @param stops what each stop trades, in flying order; at least two
   * @param holds the hold and cash of each ship
   * @param plans the cargo of each ship
   * @param added the trades with the SCU of all ships together
   * @return the plan of each ship, or nothing when some trade does not fit in full
   */
  @NotNull
  public Optional<List<CargoPlan>> add(
      @NotNull List<StopOffers> stops,
      @NotNull List<CargoHold> holds,
      @NotNull List<CargoPlan> plans,
      @NotNull List<CargoLot> added) {
    CargoChoice choice = CargoChoice.beside(stops, holds, plans);
    CargoLedger ledger = new CargoLedger(choice);
    boolean canRedistribute =
        holds.size() > 1 && added.size() > 1 && holds.getFirst().maxDistinctCommodities() > 0;
    Map<TradePath, Long> selected =
        canRedistribute ? new TreeMap<>(TradePath.FLYING_ORDER) : Map.of();
    boolean fits = true;
    for (CargoLot lot : added) {
      int path =
          IntStream.range(0, choice.paths().size())
              .filter(index -> choice.paths().get(index).carries(lot))
              .findFirst()
              .orElse(NONE);
      if (path == NONE) {
        return Optional.empty();
      }
      if (canRedistribute) {
        selected.merge(choice.paths().get(path), (long) lot.scu(), Long::sum);
      }
      if (fits && ledger.bookForAll(path, lot.scu()) < lot.scu()) {
        if (!canRedistribute) {
          return Optional.empty();
        }
        fits = false;
      }
    }
    if (fits) {
      return Optional.of(IntStream.range(0, holds.size()).mapToObj(ledger::planOf).toList());
    }
    CargoChoice order = choice.selected(List.copyOf(selected.keySet()));
    return new BudgetProgram(order)
        .distribute(selected.values().stream().mapToLong(Long::longValue).toArray());
  }
}
