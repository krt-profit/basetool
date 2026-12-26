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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueReconciliationBusyException;
import java.time.Duration;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Supplier;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** Tries a merge again whose stock lots or loadouts another transaction holds (REQ-DATA-034). */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class BusyReconciliationRetry {

  private static final int ATTEMPTS = 3;
  private static final Duration DELAY = Duration.ofMillis(25);

  /**
   * Runs a merge until it meets no held row, three times at most.
   *
   * @param merge the merge, which opens a transaction of its own each time
   * @param <T> what it answers
   * @return its answer
   * @throws CatalogueReconciliationBusyException when the last attempt meets a held row as well, or
   *     the thread is interrupted
   */
  static <T> T whileBusy(@NotNull Supplier<T> merge) {
    for (int attempt = 1; ; attempt++) {
      try {
        return merge.get();
      } catch (CatalogueReconciliationBusyException failure) {
        if (attempt >= ATTEMPTS || Thread.currentThread().isInterrupted()) {
          throw failure;
        }
        LockSupport.parkNanos(DELAY.toNanos());
        if (Thread.currentThread().isInterrupted()) {
          throw failure;
        }
      }
    }
  }
}
