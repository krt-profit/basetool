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

package de.greluc.krt.profit.basetool.backend.architecture;

import java.util.Map;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.core.ArchitecturallyEvidentType;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Releases the class graphs Spring Modulith keeps in private static caches for the life of the JVM.
 *
 * <p>{@code ApplicationModules.of} imports a graph of its own and Modulith offers no way to drop
 * it. A Modulith version that renames or retypes a cache fails {@link #release()}.
 */
final class ModulithGraphs {

  private static final String CACHE_FIELD = "CACHE";

  private ModulithGraphs() {}

  /** Empties Modulith's caches of application modules and of the types evaluated in them. */
  static void release() {
    caches().forEach(Map::clear);
  }

  /**
   * Counts what Modulith's caches hold.
   *
   * @return the number of cached application modules and evaluated types
   */
  static int held() {
    return caches().mapToInt(Map::size).sum();
  }

  private static @NotNull Stream<Map<?, ?>> caches() {
    return Stream.of(ApplicationModules.class, ArchitecturallyEvidentType.class)
        .map(ModulithGraphs::cacheOf);
  }

  private static @NotNull Map<?, ?> cacheOf(@NotNull Class<?> owner) {
    if (ReflectionTestUtils.getField(owner, CACHE_FIELD) instanceof Map<?, ?> cache) {
      return cache;
    }
    throw new IllegalStateException(owner.getName() + "." + CACHE_FIELD + " is no map");
  }
}
