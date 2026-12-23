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

package de.greluc.krt.profit.basetool.backend.dependency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Variable;

/**
 * Verifies that ojAlgo solves a cargo plan bound by capacity and starting capital to its known
 * optimum on this JVM (REQ-TRADE-034, ADR-0472).
 */
class OjAlgoLinearProgramTest {

  private static final double TOLERANCE = 1e-6;

  /**
   * Gold earns 30 per SCU at a price of 60, tin 10 at a price of 10. With 100 SCU and 3000 aUEC the
   * optimum buys 40 SCU of gold and 60 SCU of tin.
   */
  @Test
  void aBudgetBoundCargoPlanReachesItsOptimum() {
    ExpressionsBasedModel model = new ExpressionsBasedModel();
    Variable gold = model.newVariable("gold").lower(0).weight(30);
    Variable tin = model.newVariable("tin").lower(0).weight(10);
    Expression capacity = model.newExpression("capacity").upper(100);
    capacity.set(gold, 1).set(tin, 1);
    Expression capital = model.newExpression("capital").upper(3000);
    capital.set(gold, 60).set(tin, 10);

    Optimisation.Result plan = model.maximise();

    assertThat(plan.getState().isOptimal()).isTrue();
    assertThat(plan.getValue()).isCloseTo(1800, within(TOLERANCE));
    assertThat(plan.doubleValue(0)).isCloseTo(40, within(TOLERANCE));
    assertThat(plan.doubleValue(1)).isCloseTo(60, within(TOLERANCE));
  }
}
