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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Plans the most profitable cargo for a fixed stop order (REQ-TRADE-034, REQ-TRADE-035). Without a
 * binding capital the plan is optimal; with one it is the linear program's optimum brought to whole
 * SCU. An instance keeps its working memory between plans and serves one thread.
 */
public final class CargoPlanner {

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
    return hold.pays(unlimited) ? unlimited : planWithinBudget(stops, hold);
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
    return new BudgetProgram(stops, holds).solve();
  }
}
