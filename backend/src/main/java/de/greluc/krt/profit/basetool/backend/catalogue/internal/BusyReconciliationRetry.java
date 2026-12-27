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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import java.time.Duration;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Supplier;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.dao.PessimisticLockingFailureException;

/**
 * Tries a merge again that gave way to another transaction: it met a held row or lock, or
 * PostgreSQL ended it to resolve a deadlock (REQ-DATA-034).
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class BusyReconciliationRetry {

  private static final int ATTEMPTS = 5;

  /** The pause after the first attempt; each further one is twice as long. */
  private static final Duration FIRST_PAUSE = Duration.ofMillis(50);

  /**
   * Runs a merge until it gets every lock, five times at most.
   *
   * @param merge the merge, which opens a transaction of its own each time
   * @param <T> what it answers
   * @return its answer
   * @throws PessimisticLockingFailureException when the last attempt does not get a lock either, or
   *     the thread is interrupted
   */
  static <T> T whileBusy(@NotNull Supplier<T> merge) {
    Duration pause = FIRST_PAUSE;
    for (int attempt = 1; ; attempt++) {
      try {
        return merge.get();
      } catch (PessimisticLockingFailureException failure) {
        if (attempt >= ATTEMPTS || Thread.currentThread().isInterrupted()) {
          throw failure;
        }
        LockSupport.parkNanos(pause.toNanos());
        if (Thread.currentThread().isInterrupted()) {
          throw failure;
        }
        pause = pause.multipliedBy(2);
      }
    }
  }
}
