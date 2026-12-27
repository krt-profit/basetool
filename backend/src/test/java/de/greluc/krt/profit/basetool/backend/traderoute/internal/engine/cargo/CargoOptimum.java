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
import java.util.List;

/**
 * The optimum of the linear program over fractions of an SCU.
 *
 * @param profit its profit
 * @param roundingLoss the margin of one SCU of every path it uses, with what that money could still
 *     earn afterwards; rounding one path down can leave the cash for a whole SCU of the next one
 *     short
 */
record CargoOptimum(double profit, double roundingLoss) {

  /** The amount up to which the solver's error hides whether a path is used. */
  private static final double UNUSED = 1e-6;

  private static final double RELATIVE_SOLVER_ERROR = 1e-7;

  static CargoOptimum of(List<StopOffers> stops, List<CargoHold> holds) {
    List<TradePath> paths = TradePath.along(stops);
    double[] amounts = new BudgetProgram(CargoChoice.free(stops, holds)).relaxed();
    double profit = 0;
    double loss = 0;
    double[] onward = onwardGrowth(paths, stops.size());
    for (int i = 0; i < amounts.length; i++) {
      TradePath path = paths.get(i % paths.size());
      long margin = path.margin();
      profit += amounts[i] * margin;
      loss += amounts[i] > UNUSED ? margin * onward[path.sellStop()] : 0;
    }
    return new CargoOptimum(profit, loss);
  }

  /** Finds how often money in hand at a stop can be multiplied by the end of the route. */
  private static double[] onwardGrowth(List<TradePath> paths, int stops) {
    double[] growth = new double[stops];
    Arrays.fill(growth, 1);
    for (int stop = stops - 2; stop >= 0; stop--) {
      growth[stop] = growth[stop + 1];
      for (TradePath path : paths) {
        if (path.buyStop() == stop) {
          double factor = (double) path.salePrice() / path.purchasePrice();
          growth[stop] = Math.max(growth[stop], factor * growth[path.sellStop()]);
        }
      }
    }
    return growth;
  }

  /** What the solver's floating-point arithmetic may be off by. */
  double solverError() {
    return 1 + profit * RELATIVE_SOLVER_ERROR;
  }
}
