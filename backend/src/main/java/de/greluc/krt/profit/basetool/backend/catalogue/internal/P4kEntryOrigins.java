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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Withdraws the origins the entries of a stored list hold (REQ-P4K-085). */
final class P4kEntryOrigins {

  /** Non-instantiable holder of a static helper. */
  private P4kEntryOrigins() {}

  /**
   * Returns the entries of a list without their origins. A list without an origin is returned as it
   * is, so assigning the result leaves its row unchanged.
   *
   * @param entries the stored entries
   * @param origin reads an entry's origin
   * @param with copies an entry with another origin
   * @param <E> the entry type
   * @return the given list, or a new one when an entry held an origin
   */
  @NotNull
  static <E> List<E> withdrawn(
      @NotNull List<E> entries,
      @NotNull Function<E, @Nullable P4kValueOrigin> origin,
      @NotNull BiFunction<E, @Nullable P4kValueOrigin, E> with) {
    return entries.stream().map(origin).allMatch(Objects::isNull)
        ? entries
        : entries.stream().map(entry -> with.apply(entry, null)).toList();
  }
}
