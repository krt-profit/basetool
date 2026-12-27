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
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** A key makes no more calls than its budget within any span of the period's length. */
class KeyedWindowBudgetTest {

  private static final Duration PERIOD = Duration.ofMinutes(1);
  private static final int CAPACITY = 30;

  private final AtomicLong now = new AtomicLong(Long.MAX_VALUE - PERIOD.toNanos());
  private final KeyedWindowBudget<String> budget =
      new KeyedWindowBudget<>(CAPACITY, PERIOD, now::get);

  @Test
  void aKeySpendsItsBudget_andIsThenToldToWaitForItsOldestCall() {
    budget.spend("a");
    pass(Duration.ofSeconds(20));
    assertThat(allowed("a")).isEqualTo(CAPACITY - 1);

    pass(Duration.ofMillis(500));

    assertThat(budget.spend("a")).isEqualTo(40);
  }

  @Test
  void callsJustBeforeAndAfterAFullMinute_shareOneBudget() {
    budget.spend("a");
    pass(Duration.ofSeconds(59));
    assertThat(allowed("a")).isEqualTo(CAPACITY - 1);

    pass(Duration.ofSeconds(1));

    assertThat(allowed("a")).as("only the first call left the minute").isEqualTo(1);
    pass(Duration.ofSeconds(59));
    assertThat(allowed("a")).isEqualTo(CAPACITY - 1);
  }

  @Test
  void aRefusedCall_costsNothing() {
    allowed("a");
    pass(Duration.ofSeconds(59));
    budget.spend("a");

    pass(Duration.ofSeconds(1));

    assertThat(allowed("a")).isEqualTo(CAPACITY);
  }

  @Test
  void keysDoNotShareCalls() {
    allowed("a");

    assertThat(budget.spend("b")).isZero();
    assertThat(budget.spend("a")).isPositive();
  }

  /**
   * Calls until the budget refuses.
   *
   * @param key the key
   * @return how many calls it allowed
   */
  private int allowed(String key) {
    int calls = 0;
    while (budget.spend(key) == 0) {
      calls++;
    }
    return calls;
  }

  private void pass(Duration time) {
    now.addAndGet(time.toNanos());
  }
}
