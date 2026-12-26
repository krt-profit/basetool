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

package de.greluc.krt.profit.basetool.frontend.kernel.backend;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.jetbrains.annotations.NotNull;

/**
 * Counts the evictions of each {@link CacheDomain}. The count is part of every cache key, so the
 * answer of a read that began before an eviction is stored under a key nobody asks for afterwards
 * (REQ-DATA-007).
 */
class CatalogueGenerations {

  private final ConcurrentMap<CacheDomain, Long> generations = new ConcurrentHashMap<>();

  /**
   * Returns the key a catalogue is read under until the next eviction of its domain.
   *
   * @param catalog the catalogue
   * @return its current key
   */
  @NotNull
  Key keyOf(@NotNull CachedCatalog catalog) {
    return new Key(catalog, generations.getOrDefault(catalog.getDomain(), 0L));
  }

  /**
   * Retires every key of a domain.
   *
   * @param domain the evicted domain
   */
  void advance(@NotNull CacheDomain domain) {
    generations.merge(domain, 1L, Long::sum);
  }

  /**
   * The cache key of a catalogue.
   *
   * @param catalog the catalogue
   * @param generation the number of evictions of its domain before the read
   */
  record Key(@NotNull CachedCatalog catalog, long generation) {}
}
