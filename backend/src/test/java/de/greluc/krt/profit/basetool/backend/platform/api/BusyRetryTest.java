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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;

/**
 * Background work that gave way is tried again a bounded number of times, any other failure not.
 */
class BusyRetryTest {

  private final AtomicInteger attempts = new AtomicInteger();

  @AfterEach
  void clearTheInterrupt() {
    Thread.interrupted();
  }

  @Test
  void workThatGaveWay_isTriedAgain_untilItGetsItsLocks() {
    String answer =
        BusyRetry.whileBusy(() -> {
          if (attempts.incrementAndGet() < 3) {
            throw new CannotAcquireLockException("held");
          }
          return "stored";
        });

    assertThat(answer).isEqualTo("stored");
    assertThat(attempts).hasValue(3);
  }

  @Test
  void workThatStaysBusy_failsAfterTheLastAttempt() {
    assertThatThrownBy(() -> BusyRetry.whileBusy(this::giveWay, _ -> true))
        .isInstanceOf(CannotAcquireLockException.class);

    assertThat(attempts).hasValue(BusyRetry.ATTEMPTS);
  }

  @Test
  void anotherFailure_endsTheWorkAtOnce() {
    assertThatThrownBy(() -> BusyRetry.whileBusy(this::giveWay, _ -> false))
        .isInstanceOf(CannotAcquireLockException.class);

    assertThat(attempts).hasValue(1);
  }

  @Test
  void anInterruptedThread_doesNotTryAgain() {
    Thread.currentThread().interrupt();

    assertThatThrownBy(() -> BusyRetry.whileBusy(this::giveWay, _ -> true))
        .isInstanceOf(CannotAcquireLockException.class);

    assertThat(attempts).hasValue(1);
  }

  private void giveWay() {
    attempts.incrementAndGet();
    throw new CannotAcquireLockException("held");
  }
}
