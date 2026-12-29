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

import java.time.Duration;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Predicate;
import java.util.function.Supplier;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.dao.PessimisticLockingFailureException;

/**
 * Tries background work again that gave way to another transaction: it met a held row or lock, or
 * PostgreSQL ended it to resolve a deadlock (REQ-DATA-034, REQ-XCH-034). The caller holds no
 * transaction, so nothing is locked during a pause.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class BusyRetry {

  /** How often the work is tried at most. */
  public static final int ATTEMPTS = 5;

  /** The pause after the first attempt; each further one is twice as long. */
  private static final Duration FIRST_PAUSE = Duration.ofMillis(50);

  /**
   * Runs work until it gets every lock, {@link #ATTEMPTS} times at most.
   *
   * @param work the work, which opens a transaction of its own each time
   * @param <T> what it answers
   * @return its answer
   * @throws PessimisticLockingFailureException when the last attempt does not get a lock either, or
   *     the thread is interrupted
   */
  public static <T> T whileBusy(@NotNull Supplier<T> work) {
    return whileBusy(work, PessimisticLockingFailureException.class::isInstance);
  }

  /**
   * Runs work until it no longer fails as busy, {@link #ATTEMPTS} times at most. Any other failure
   * ends it at once.
   *
   * @param work the work, which opens a transaction of its own each time
   * @param busy tells whether a failure means that the work gave way
   */
  public static void whileBusy(@NotNull Runnable work, @NotNull Predicate<RuntimeException> busy) {
    whileBusy(
        () -> {
          work.run();
          return true;
        },
        busy);
  }

  private static <T> T whileBusy(
      @NotNull Supplier<T> work, @NotNull Predicate<RuntimeException> busy) {
    Duration pause = FIRST_PAUSE;
    for (int attempt = 1; ; attempt++) {
      try {
        return work.get();
      } catch (RuntimeException failure) {
        if (!busy.test(failure) || attempt >= ATTEMPTS || Thread.currentThread().isInterrupted()) {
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
