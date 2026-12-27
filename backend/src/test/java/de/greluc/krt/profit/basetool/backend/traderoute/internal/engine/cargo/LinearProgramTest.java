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
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;
import org.ojalgo.array.operation.NativeLibrary;

/** The engine's linear programs reach their optimum and are solved in Java only (ADR-0472). */
class LinearProgramTest {

  private static final double TOLERANCE = 1e-6;

  /**
   * Gold earns 30 per SCU at a price of 60, tin 10 at a price of 10. With 100 SCU and 3000 aUEC the
   * optimum buys 40 SCU of gold and 60 SCU of tin.
   */
  @Test
  void aBudgetBoundCargoPlan_reachesItsOptimum() {
    double[] plan = budgetBoundPlan();

    assertThat(plan[0]).isCloseTo(40, within(TOLERANCE));
    assertThat(plan[1]).isCloseTo(60, within(TOLERANCE));
  }

  @Test
  void aVariablesOwnUpperBound_holds() {
    LinearProgram program = new LinearProgram();
    int gold = program.variable(30, 5);
    program.limit(100, new int[] {gold}, new double[] {1});

    assertThat(program.maximise()[gold]).isCloseTo(5, within(TOLERANCE));
  }

  @Test
  void aProgramWithoutVariables_hasAnEmptyPlan() {
    assertThat(new LinearProgram().maximise()).isEmpty();
  }

  @Test
  void aSystemLinearAlgebraLibrary_isNeverUsed() {
    budgetBoundPlan();

    assertThat(System.getProperty(NativeLibrary.PROPERTY_LIBRARY)).isEqualTo(NativeLibrary.NONE);
    assertThat(NativeLibrary.isAvailable()).isFalse();
  }

  private static double[] budgetBoundPlan() {
    LinearProgram program = new LinearProgram();
    int gold = program.variable(30, 100);
    int tin = program.variable(10, 100);
    program.limit(100, new int[] {gold, tin}, new double[] {1, 1});
    program.limit(3000, new int[] {gold, tin}, new double[] {60, 10});
    return program.maximise();
  }
}
