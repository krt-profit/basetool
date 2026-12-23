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

package de.greluc.krt.profit.basetool.backend.platform.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/** Covers the shared token budget: one bucket per key, refused with the wait for the next token. */
class KeyedTokenBudgetTest {

  private static final Duration PERIOD = Duration.ofMinutes(10);

  @Test
  void aKeySpendsItsCapacity_andIsThenToldToWait() {
    KeyedTokenBudget<String> budget = KeyedTokenBudget.refilledPerPeriod(2, PERIOD);

    assertThat(budget.spend("a")).isZero();
    assertThat(budget.spend("a")).isZero();
    assertThat(budget.spend("a")).isBetween(1L, PERIOD.toSeconds());
  }

  @Test
  void keysDoNotShareTokens() {
    KeyedTokenBudget<String> budget = KeyedTokenBudget.refilledPerPeriod(1, PERIOD);
    budget.spend("a");

    assertThat(budget.spend("b")).isZero();
    assertThat(budget.spend("a")).isPositive();
  }

  @Test
  void aGradualRefill_asksForTheTimeOfOneToken_andAPeriodRefillForTheRestOfThePeriod() {
    KeyedTokenBudget<String> gradual = KeyedTokenBudget.refilledGradually(10, 10, PERIOD);
    KeyedTokenBudget<String> perPeriod = KeyedTokenBudget.refilledPerPeriod(10, PERIOD);
    for (int call = 0; call < 10; call++) {
      gradual.spend("a");
      perPeriod.spend("a");
    }

    assertThat(gradual.spend("a")).isLessThanOrEqualTo(PERIOD.toSeconds() / 10);
    assertThat(perPeriod.spend("a")).isGreaterThan(PERIOD.toSeconds() / 2);
  }
}
