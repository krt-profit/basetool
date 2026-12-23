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

package de.greluc.krt.profit.basetool.backend.kernel;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Copies the sets of a request DTO that a caller may leave out. */
public final class RequestSets {

  private RequestSets() {}

  /**
   * Copies a set. A {@code null} element survives, so the validation can refuse it.
   *
   * @param given the set, or {@code null} when the request leaves it out
   * @param fallback what a request without the set means
   * @param <T> the element type
   * @return an unmodifiable copy in the order given
   */
  @NotNull
  @Unmodifiable
  public static <T> Set<T> copyOr(@Nullable Set<T> given, @NotNull Set<T> fallback) {
    return Collections.unmodifiableSet(new LinkedHashSet<>(given == null ? fallback : given));
  }
}
