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

import java.util.Collection;
import org.jetbrains.annotations.NotNull;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.interceptor.BasicOperation;
import org.springframework.cache.interceptor.CacheOperationInvocationContext;
import org.springframework.cache.interceptor.CachePutOperation;
import org.springframework.cache.interceptor.CacheableOperation;
import org.springframework.cache.interceptor.SimpleCacheResolver;

/**
 * Opens each {@link EvictionGuardedCache} for one read before a {@code @Cacheable} method runs
 * (REQ-DATA-011).
 */
public class EvictionGuardedCacheResolver extends SimpleCacheResolver {

  /**
   * Creates the resolver.
   *
   * @param cacheManager holds the caches
   */
  EvictionGuardedCacheResolver(@NotNull CacheManager cacheManager) {
    super(cacheManager);
  }

  /**
   * Resolves the caches an operation names.
   *
   * @param context the cache operation
   * @return its caches, opened for one read when the operation is a {@code @Cacheable}
   * @throws IllegalStateException for {@code sync = true} and for a {@code @CachePut}, whose values
   *     are stored past the guard
   */
  @NotNull
  @Override
  public Collection<? extends Cache> resolveCaches(
      @NotNull CacheOperationInvocationContext<?> context) {
    BasicOperation operation = context.getOperation();
    if (storesPastTheGuard(operation)) {
      throw new IllegalStateException(
          "@Cacheable(sync = true) and @CachePut escape the eviction guard: "
              + context.getMethod());
    }
    Collection<? extends Cache> caches = super.resolveCaches(context);
    return operation instanceof CacheableOperation
        ? caches.stream().map(EvictionGuardedCacheResolver::openForOneRead).toList()
        : caches;
  }

  private static boolean storesPastTheGuard(@NotNull BasicOperation operation) {
    return operation instanceof CachePutOperation
        || (operation instanceof CacheableOperation cacheable && cacheable.isSync());
  }

  @NotNull
  private static Cache openForOneRead(@NotNull Cache cache) {
    return cache instanceof EvictionGuardedCache guarded ? guarded.forOneRead() : cache;
  }
}
