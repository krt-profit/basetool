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
import java.util.concurrent.atomic.AtomicLong;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.core.Ordered;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * A Caffeine cache that keeps no value read before an eviction, and none read between an eviction
 * and the end of the transaction it ran in (REQ-DATA-011). It guards the reads opened with {@link
 * #forOneRead()}, not a store on the cache itself.
 */
public class EvictionGuardedCache extends CaffeineCache {

  private final Object lock = new Object();

  private final TransactionSynchronization clearAtTheEnd = new ClearAtTheEnd();

  /** The number of evictions; raised under {@link #lock}, which a store holds as well. */
  private final AtomicLong evictions = new AtomicLong();

  /**
   * Wraps a native cache that never holds {@code null}.
   *
   * @param name the cache name
   * @param cache the native cache
   */
  EvictionGuardedCache(@NotNull String name, @NotNull Cache<Object, Object> cache) {
    super(name, cache, false);
  }

  /**
   * Opens the cache for one read; call before the value is read from its source.
   *
   * @return the same cache, which stores a value only until the next eviction, and none for a
   *     transaction that has evicted
   */
  @NotNull
  CaffeineCache forOneRead() {
    return new OneRead(evictions.get());
  }

  @Override
  public void evict(@NotNull Object key) {
    retire();
    super.evict(key);
  }

  @Override
  public boolean evictIfPresent(@NotNull Object key) {
    retire();
    return super.evictIfPresent(key);
  }

  @Override
  public void clear() {
    retire();
    super.clear();
  }

  @Override
  public boolean invalidate() {
    retire();
    return super.invalidate();
  }

  private void retire() {
    refuseRunningReads();
    if (TransactionSynchronizationManager.isSynchronizationActive() && !clearsAtTheEnd()) {
      TransactionSynchronizationManager.registerSynchronization(clearAtTheEnd);
    }
  }

  /**
   * Answers whether the current transaction has evicted from this cache.
   *
   * @return {@code true} until the transaction has ended
   */
  private boolean clearsAtTheEnd() {
    return TransactionSynchronizationManager.isSynchronizationActive()
        && TransactionSynchronizationManager.getSynchronizations().contains(clearAtTheEnd);
  }

  private void refuseRunningReads() {
    synchronized (lock) {
      evictions.incrementAndGet();
    }
  }

  private void clearNow() {
    refuseRunningReads();
    super.clear();
  }

  /** The cache as one read sees it. */
  private final class OneRead extends CaffeineCache {

    private final long evictionsBefore;

    private OneRead(long evictionsBefore) {
      super(
          EvictionGuardedCache.this.getName(),
          EvictionGuardedCache.this.getNativeCache(),
          EvictionGuardedCache.this.isAllowNullValues());
      this.evictionsBefore = evictionsBefore;
    }

    @Override
    public void put(@NotNull Object key, @Nullable Object value) {
      synchronized (lock) {
        if (mayStore()) {
          super.put(key, value);
        }
      }
    }

    @Nullable
    @Override
    public ValueWrapper putIfAbsent(@NotNull Object key, @Nullable Object value) {
      synchronized (lock) {
        return mayStore() ? super.putIfAbsent(key, value) : get(key);
      }
    }

    private boolean mayStore() {
      return evictions.get() == evictionsBefore && !clearsAtTheEnd();
    }
  }

  /** Clears the cache once the change is visible to others, before anyone is told about it. */
  private final class ClearAtTheEnd implements TransactionSynchronization {

    @Override
    public int getOrder() {
      return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public void afterCommit() {
      clearNow();
    }

    @Override
    public void afterCompletion(int status) {
      if (status != STATUS_COMMITTED) {
        clearNow();
      }
    }
  }
}
