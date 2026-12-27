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

package de.greluc.krt.profit.basetool.backend.kernel;

import org.jetbrains.annotations.NotNull;
import org.springframework.core.Ordered;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Retires state held in memory at the commit that makes it stale, before anyone is told of the
 * change. A transactional event listener comes too late for that: it runs after every {@code
 * afterCommit}, and after each such listener ahead of it.
 */
public final class FirstAtCommit {

  private FirstAtCommit() {}

  /**
   * Runs an action at the commit of the running transaction, ahead of whatever else acts on it, and
   * not at all when the transaction rolls back. Outside a transaction, a method that suspends it
   * included, the action runs at once; asked for by a step of the commit itself, it runs when the
   * transaction completes.
   *
   * @param action retires the state; it must not throw, which would skip the steps after it
   */
  public static void run(@NotNull Runnable action) {
    // A scope without a transaction offers synchronization too, but has no commit to wait for.
    if (TransactionSynchronizationManager.isSynchronizationActive()
        && TransactionSynchronizationManager.isActualTransactionActive()) {
      TransactionSynchronizationManager.registerSynchronization(new Step(action));
    } else {
      action.run();
    }
  }

  /** Runs the action once, unless the transaction has rolled back. */
  private static final class Step implements TransactionSynchronization {

    private final Runnable action;

    private boolean ran;

    private Step(@NotNull Runnable action) {
      this.action = action;
    }

    @Override
    public int getOrder() {
      return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public void afterCommit() {
      ran = true;
      action.run();
    }

    @Override
    public void afterCompletion(int status) {
      if (!ran && status != STATUS_ROLLED_BACK) {
        action.run();
      }
    }
  }
}
