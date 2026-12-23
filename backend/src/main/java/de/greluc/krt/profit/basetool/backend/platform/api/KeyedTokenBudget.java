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
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;

/**
 * One budget of calls that every key spends on its own, held in a token bucket per key of this
 * instance. The number of tracked keys is bounded; a key that rests for an hour, or for one refill
 * period if that is longer, starts again with a full budget.
 *
 * @param <K> the type of the key, for example a member's id
 */
public final class KeyedTokenBudget<K> {

  private static final long MAX_TRACKED_KEYS = 50_000L;
  private static final Duration MIN_IDLE_EXPIRY = Duration.ofHours(1);
  private static final long NANOS_PER_SECOND = TimeUnit.SECONDS.toNanos(1);

  private final Bandwidth limit;
  private final Cache<K, Bucket> buckets;

  private KeyedTokenBudget(@NotNull Bandwidth limit, @NotNull Duration period) {
    this.limit = limit;
    this.buckets =
        Caffeine.newBuilder()
            .expireAfterAccess(period.compareTo(MIN_IDLE_EXPIRY) > 0 ? period : MIN_IDLE_EXPIRY)
            .maximumSize(MAX_TRACKED_KEYS)
            .build();
  }

  /**
   * Creates a budget whose tokens come back one by one, spread over the period.
   *
   * @param capacity the tokens a key can spend at once
   * @param refillTokens the tokens that come back within one period
   * @param period the refill period
   * @param <K> the type of the key
   * @return the budget, full for every key
   */
  public static <K> @NotNull KeyedTokenBudget<K> refilledGradually(
      int capacity, int refillTokens, @NotNull Duration period) {
    return new KeyedTokenBudget<>(
        Bandwidth.builder().capacity(capacity).refillGreedy(refillTokens, period).build(), period);
  }

  /**
   * Creates a budget whose tokens come back together, one period after a key's first call and at
   * every period after that.
   *
   * @param capacity the tokens a key can spend per period
   * @param period the refill period
   * @param <K> the type of the key
   * @return the budget, full for every key
   */
  public static <K> @NotNull KeyedTokenBudget<K> refilledPerPeriod(
      int capacity, @NotNull Duration period) {
    return new KeyedTokenBudget<>(
        Bandwidth.builder().capacity(capacity).refillIntervally(capacity, period).build(), period);
  }

  /**
   * Spends one token of a key.
   *
   * @param key whose budget the call spends
   * @return {@code 0} when the token was spent, otherwise the whole seconds until the next one, at
   *     least 1
   */
  public long spend(@NotNull K key) {
    ConsumptionProbe probe =
        buckets
            .get(key, _ -> Bucket.builder().addLimit(limit).build())
            .tryConsumeAndReturnRemaining(1);
    return probe.isConsumed()
        ? 0
        : Math.max(1, Math.ceilDiv(probe.getNanosToWaitForRefill(), NANOS_PER_SECOND));
  }
}
