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

import org.jetbrains.annotations.NotNull;
import org.ojalgo.array.operation.NativeLibrary;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation;

/**
 * A maximisation over non-negative variables under upper limits, the one place the engine uses
 * ojAlgo. It keeps ojAlgo off a system BLAS library, which some hosts have and others do not, so a
 * program has the same result on every one of them (ADR-0472).
 */
final class LinearProgram {

  static {
    System.setProperty(NativeLibrary.PROPERTY_LIBRARY, NativeLibrary.NONE);
  }

  private final ExpressionsBasedModel model = new ExpressionsBasedModel();
  private int limits;

  /**
   * Adds a variable between zero and an upper bound.
   *
   * @param profit what one unit of it adds to the result
   * @param upper the most it may take
   * @return its index in the plan
   */
  int variable(double profit, double upper) {
    int index = model.countVariables();
    model.newVariable("v" + index).lower(0).upper(upper).weight(profit);
    return index;
  }

  /** Requires a selected trade's share on a ship to use whole SCU. */
  void whole(int index) {
    model.options.parallelism(1);
    model.getVariable(index).integer(true);
  }

  /** Seeds a variable from a known feasible allocation. */
  void startAt(int index, double value) {
    model.getVariable(index).setValue(value);
  }

  /** One switch shared by all paths that carry a commodity on one leg of one ship. */
  int indicator() {
    model.options.parallelism(1);
    int index = model.countVariables();
    model.newVariable("v" + index).binary();
    return index;
  }

  /**
   * Limits a weighted sum of variables.
   *
   * @param upper the most the sum may take
   * @param variables the indices of the variables in the sum
   * @param factors the factor of each of them, in the same order
   */
  void limit(double upper, int @NotNull [] variables, double @NotNull [] factors) {
    Expression sum = model.newExpression("l" + limits++).upper(upper);
    for (int i = 0; i < variables.length; i++) {
      sum.set(variables[i], factors[i]);
    }
  }

  /**
   * Solves the program.
   *
   * @return the value of each variable by its index
   * @throws IllegalStateException when no optimum is found
   */
  double @NotNull [] maximise() {
    int variables = model.countVariables();
    double[] plan = new double[variables];
    if (variables == 0) {
      return plan;
    }
    Optimisation.Result result = model.maximise();
    if (!result.getState().isOptimal()) {
      throw new IllegalStateException("no optimum: " + result.getState());
    }
    for (int i = 0; i < variables; i++) {
      plan[i] = result.doubleValue(i);
    }
    return plan;
  }
}
