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

package de.greluc.krt.profit.basetool.frontend.kernel.web;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * An answer of the backend about one surface, remembered for a short while, because the sidebar
 * asks on every page. A failed or empty read is not remembered, so a member the backend refuses
 * never hides the surface from everyone else. For {@link #current()} a session gate's refusal is
 * such a failure, because the sidebar also renders on the pages a gate leaves open; only a lost
 * session propagates (ADR-0385). An answer read before an eviction is not remembered after it.
 *
 * @param <T> what the backend answers
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class RememberedAnswer<T> {

  /** How long a successful answer is kept. */
  public static final Duration TTL = Duration.ofSeconds(30);

  /** The surface's constant name for the log line. */
  private final String surface;

  /** Reads the answer from the backend; {@code null} when it had no body. */
  private final Supplier<? extends @Nullable T> backend;

  /** Monotonic nanosecond clock the answer ages by. */
  private final LongSupplier nanoClock;

  /** The last answer, an instance of its own after every eviction. */
  private final AtomicReference<Remembered<T>> remembered =
      new AtomicReference<>(new Remembered<>(null, 0));

  /**
   * Creates an answer nobody asked for yet.
   *
   * @param surface the surface's constant name for the log line
   * @param backend reads the answer from the backend; {@code null} when it had no body
   */
  public RememberedAnswer(
      @NotNull String surface, @NotNull Supplier<? extends @Nullable T> backend) {
    this(surface, backend, System::nanoTime);
  }

  /**
   * Returns the remembered answer, or asks the backend; a failed read is unknown.
   *
   * @return the answer, or {@code null} while it is unknown
   */
  public @Nullable T current() {
    try {
      return read();
    } catch (RuntimeException e) {
      SectionFallback.rethrowIfReauthenticationRequired(e);
      log.debug("State of {} unavailable: {}", surface, e.getMessage());
      return null;
    }
  }

  /**
   * Returns the remembered answer, or asks the backend and lets its failure through.
   *
   * @return the answer, or {@code null} when it had no body
   */
  public @Nullable T read() {
    Remembered<T> last = remembered.get();
    if (last.answer() != null && nanoClock.getAsLong() - last.readAt() < TTL.toNanos()) {
      return last.answer();
    }
    T answer = backend.get();
    if (answer != null) {
      remembered.compareAndSet(last, new Remembered<>(answer, nanoClock.getAsLong()));
    }
    return answer;
  }

  /** Forgets the remembered answer, as an admin has just changed it. */
  public void evict() {
    remembered.set(new Remembered<>(null, 0));
  }

  /**
   * An answer and when it came.
   *
   * @param answer the answer, or {@code null} while none is remembered
   * @param readAt the clock reading at the answer
   * @param <T> what the backend answers
   */
  private record Remembered<T>(@Nullable T answer, long readAt) {}
}
