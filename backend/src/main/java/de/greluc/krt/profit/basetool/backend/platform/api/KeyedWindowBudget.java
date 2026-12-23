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

import com.github.benmanes.caffeine.cache.Cache;
import java.time.Duration;
import java.util.function.LongSupplier;
import org.jetbrains.annotations.NotNull;

/**
 * One budget of calls that every key spends on its own, counted over every span of the period's
 * length: a call comes back exactly one period after it was made, so no span holds more calls than
 * the budget. The number of tracked keys is bounded; a key that rests for an hour, or for one
 * period if that is longer, starts again with a full budget.
 *
 * @param <K> the type of the key, for example a member's id
 */
public final class KeyedWindowBudget<K> {

  private final int capacity;
  private final long periodNanos;
  private final LongSupplier nanoTime;
  private final Cache<K, Window> windows;

  /**
   * Creates a budget, full for every key.
   *
   * @param capacity the calls a key can make within any span of the period's length, at least 1
   * @param period the length of the span
   */
  public KeyedWindowBudget(int capacity, @NotNull Duration period) {
    this(capacity, period, System::nanoTime);
  }

  /**
   * Creates a budget on a chosen time source.
   *
   * @param capacity the calls a key can make within any span of the period's length, at least 1
   * @param period the length of the span
   * @param nanoTime the time source, as {@link System#nanoTime()}
   */
  KeyedWindowBudget(int capacity, @NotNull Duration period, @NotNull LongSupplier nanoTime) {
    this.capacity = capacity;
    this.periodNanos = period.toNanos();
    this.nanoTime = nanoTime;
    this.windows = KeyedTokenBudget.boundedCache(period);
  }

  /**
   * Spends one call of a key.
   *
   * @param key whose budget the call spends
   * @return {@code 0} when the call was spent, otherwise the whole seconds until the next one, at
   *     least 1
   */
  public long spend(@NotNull K key) {
    return windows.get(key, _ -> new Window()).spend();
  }

  /** The times of one key's latest calls, a ring that overwrites its oldest one. */
  private final class Window {

    private final long[] spentAt = new long[capacity];
    private int calls;
    private int oldest;

    /**
     * Notes a call unless the budget is spent.
     *
     * @return {@code 0}, or the whole seconds until the oldest call leaves the span
     */
    private synchronized long spend() {
      long now = nanoTime.getAsLong();
      if (calls < capacity) {
        spentAt[calls++] = now;
        return 0;
      }
      long wait = periodNanos - (now - spentAt[oldest]);
      if (wait > 0) {
        return Math.ceilDiv(wait, KeyedTokenBudget.NANOS_PER_SECOND);
      }
      spentAt[oldest] = now;
      oldest = (oldest + 1) % capacity;
      return 0;
    }
  }
}
