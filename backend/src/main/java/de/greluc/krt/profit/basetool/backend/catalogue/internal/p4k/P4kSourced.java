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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.List;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A value of the catalogue together with its origin (REQ-P4K-085), or why there is none.
 *
 * @param value the value, or {@code null} when the catalogue carries none
 * @param origin the value's origin; {@link P4kValueOrigin#ENCRYPTED} for an absent value
 * @param gap why there is no value, or {@code null} for a value
 * @param <T> the value type
 */
public record P4kSourced<T>(
    @Nullable T value, @NotNull P4kValueOrigin origin, @Nullable P4kGap gap) {

  /**
   * Keeps a gap with a missing value only.
   *
   * @param value the value
   * @param origin the origin
   * @param gap the gap, {@link P4kGap#UNSTATED} for a missing value without one
   */
  public P4kSourced {
    if (value != null) {
      gap = null;
    } else if (gap == null) {
      gap = P4kGap.UNSTATED;
    }
  }

  /**
   * Pairs a value with its origin; {@code null} is a value the source leaves out.
   *
   * @param value the value, or {@code null}
   * @param origin the value's origin
   */
  public P4kSourced(@Nullable T value, @NotNull P4kValueOrigin origin) {
    this(value, origin, null);
  }

  /**
   * Returns the absent value.
   *
   * @param <T> the value type
   * @return a value the source leaves out, with the origin {@link P4kValueOrigin#ENCRYPTED}
   */
  @NotNull
  public static <T> P4kSourced<T> absent() {
    return missing(P4kGap.UNSTATED);
  }

  /**
   * Returns a missing value.
   *
   * @param gap why there is none
   * @param <T> the value type
   * @return a value of {@code null} with the origin {@link P4kValueOrigin#ENCRYPTED}
   */
  @NotNull
  public static <T> P4kSourced<T> missing(@NotNull P4kGap gap) {
    return new P4kSourced<>(null, P4kValueOrigin.ENCRYPTED, gap);
  }

  /**
   * Pairs a value with its origin.
   *
   * @param value the value, or {@code null}
   * @param origin the value's origin
   * @param <T> the value type
   * @return the value with its origin, the absent value for {@code null}
   */
  @NotNull
  public static <T> P4kSourced<T> of(@Nullable T value, @NotNull P4kValueOrigin origin) {
    return value == null ? absent() : new P4kSourced<>(value, origin);
  }

  /**
   * Narrows the origin by that of a cell the value was reached through.
   *
   * @param other the other origin
   * @return the value with the stricter origin, a missing value unchanged
   */
  @NotNull
  public P4kSourced<T> and(@NotNull P4kValueOrigin other) {
    return value == null ? this : new P4kSourced<>(value, origin.and(other));
  }

  /**
   * Converts the value, keeping its origin or its gap.
   *
   * @param conversion the conversion, {@code null} for a value it cannot read
   * @param <V> the converted type
   * @return the converted value, {@link P4kGap#UNREADABLE} when the conversion yields none
   */
  @NotNull
  public <V> P4kSourced<V> map(@NotNull Function<T, @Nullable V> conversion) {
    if (value == null) {
      return missing(gap == null ? P4kGap.UNSTATED : gap);
    }
    V converted = conversion.apply(value);
    return converted == null ? missing(P4kGap.UNREADABLE) : new P4kSourced<>(converted, origin);
  }

  /**
   * Converts the value into one the Basetool may not know, keeping its origin or its gap.
   *
   * @param conversion the conversion, {@code null} for a value the Basetool does not know
   * @param <V> the converted type
   * @return the converted value, {@link P4kGap#UNSTATED} when the conversion yields none
   */
  @NotNull
  public <V> P4kSourced<V> resolve(@NotNull Function<T, @Nullable V> conversion) {
    if (value == null) {
      return map(conversion);
    }
    return of(conversion.apply(value), origin);
  }

  /**
   * Reads a list the source leaves out as an empty one.
   *
   * @param list the list
   * @param <T> the entry type
   * @return the list, an empty one of the origin {@link P4kValueOrigin#ENCRYPTED} for one the
   *     source leaves out
   */
  @NotNull
  public static <T> P4kSourced<List<T>> orEmpty(@NotNull P4kSourced<List<T>> list) {
    return list.gap() == P4kGap.UNSTATED
        ? new P4kSourced<>(List.of(), P4kValueOrigin.ENCRYPTED)
        : list;
  }

  /**
   * Whether a stored value outlives this one.
   *
   * @return {@code true} for a missing value unless the source leaves it out
   */
  public boolean keepsStored() {
    return gap == P4kGap.UNREADABLE || gap == P4kGap.UNKNOWN;
  }
}
