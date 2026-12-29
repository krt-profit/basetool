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
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Bounds how long a transaction waits for locks: for a write someone waits for in a browser, which
 * is refused while its sender still listens and cannot commit unseen (ADR-0421), and for a
 * background write that gives way to the others (REQ-DATA-034).
 */
@Component
@RequiredArgsConstructor
public class LockWaitBound {

  /**
   * How long a member's own write waits for the loaner locks, for each ship it locks, for the items
   * it newly names and for the patch-change history, and an undo for each lock after the Profit
   * hierarchy. It stays well under the frontend's 3 s socket read timeout.
   */
  public static final Duration MEMBER_WRITE = Duration.ofMillis(1500);

  /** The shortest wait PostgreSQL can be given; its {@code 0} stands for an unbounded one. */
  private static final long SHORTEST_WAIT_MILLIS = 1;

  /** What a lock still waits when the transaction used its bound up, enough for a short write. */
  private static final Duration LAST_WAIT = Duration.ofMillis(100);

  private final JdbcTemplate jdbc;

  /**
   * Takes locks one after the other in the running transaction and waits at most {@code bound} for
   * all of them together, then puts the transaction's own {@code lock_timeout} back. A statement
   * that locks several rows may wait for each of them as long as the locks before it left.
   *
   * @param bound the longest wait of all locks together
   * @param locks the locks, each with one statement that takes them
   * @throws org.springframework.dao.PessimisticLockingFailureException when the bound ran out; the
   *     transaction can only roll back
   */
  public void within(@NotNull Duration bound, @NotNull Runnable... locks) {
    String own = ownSetting();
    long start = System.nanoTime();
    for (Runnable lock : locks) {
      long left = bound.toMillis() - TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
      waitAtMost(Math.max(SHORTEST_WAIT_MILLIS, left) + "ms");
      lock.run();
    }
    waitAtMost(own);
  }

  /**
   * Runs one statement that locks rows and reads something, with each of its lock waits bounded,
   * then puts the transaction's own {@code lock_timeout} back.
   *
   * @param bound the longest wait for one row
   * @param lock the statement
   * @param <T> what the statement reads
   * @return what the statement read
   * @throws org.springframework.dao.PessimisticLockingFailureException when the bound ran out; the
   *     transaction can only roll back
   */
  public <T> T reading(@NotNull Duration bound, @NotNull Supplier<T> lock) {
    String own = ownSetting();
    waitAtMost(bound.toMillis() + "ms");
    T read = lock.get();
    waitAtMost(own);
    return read;
  }

  /**
   * Does what {@link #reading} does for a write that may have waited for other locks before: the
   * bound counts from the start of the running transaction, so all those waits share it. A short
   * wait is always left.
   *
   * @param bound the longest wait since the transaction began
   * @param lock the statement
   * @param <T> what the statement reads
   * @return what the statement read
   * @throws org.springframework.dao.PessimisticLockingFailureException when the bound ran out; the
   *     transaction can only roll back
   */
  public <T> T readingSinceStart(@NotNull Duration bound, @NotNull Supplier<T> lock) {
    Duration left = bound.minus(transactionAge());
    return reading(left.compareTo(LAST_WAIT) < 0 ? LAST_WAIT : left, lock);
  }

  /**
   * Bounds each lock wait from here to the end of the running transaction, the ones of its commit
   * included.
   *
   * @param bound the longest wait for one lock; a statement that needs longer fails with a {@link
   *     org.springframework.dao.PessimisticLockingFailureException}, and the transaction can only
   *     roll back
   */
  public void untilTransactionEnds(@NotNull Duration bound) {
    waitAtMost(bound.toMillis() + "ms");
  }

  private @NotNull Duration transactionAge() {
    return Duration.ofMillis(
        Objects.requireNonNull(
            jdbc.queryForObject(
                "SELECT CAST(1000 * EXTRACT(EPOCH FROM clock_timestamp() - transaction_timestamp())"
                    + " AS bigint)",
                Long.class)));
  }

  private @NotNull String ownSetting() {
    return Objects.requireNonNull(
        jdbc.queryForObject("SELECT current_setting('lock_timeout')", String.class));
  }

  private void waitAtMost(@NotNull String timeout) {
    jdbc.queryForObject("SELECT set_config('lock_timeout', ?, true)", String.class, timeout);
  }
}
