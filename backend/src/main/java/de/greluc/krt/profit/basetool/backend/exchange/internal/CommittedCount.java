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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import io.micrometer.core.instrument.Counter;
import org.jetbrains.annotations.NotNull;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Counts what a transaction did once it has committed, so a rollback counts nothing. */
final class CommittedCount {

  private CommittedCount() {}

  /**
   * Adds one after the commit, or at once without a transaction.
   *
   * @param counter the counter
   */
  static void of(@NotNull Counter counter) {
    of(counter, 1);
  }

  /**
   * Adds an amount after the commit, or at once without a transaction.
   *
   * @param counter the counter
   * @param amount the amount
   */
  static void of(@NotNull Counter counter, int amount) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      counter.increment(amount);
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            counter.increment(amount);
          }
        });
  }
}
