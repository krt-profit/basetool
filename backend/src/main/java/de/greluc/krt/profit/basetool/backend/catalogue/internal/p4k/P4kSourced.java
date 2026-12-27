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

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.ArrayList;
import java.util.Collections;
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
 * @param draft what could be read of a value that is not usable as a whole, else {@code null}
 * @param <T> the value type
 */
public record P4kSourced<T>(
    @Nullable T value,
    @NotNull P4kValueOrigin origin,
    @Nullable P4kGap gap,
    @JsonIgnore @Nullable P4kDraft<T> draft) {

  /**
   * Keeps a gap and a draft with a missing value only.
   *
   * @param value the value
   * @param origin the origin
   * @param gap the gap, {@link P4kGap#UNSTATED} for a missing value without one
   * @param draft the draft
   */
  public P4kSourced {
    if (value != null) {
      gap = null;
      draft = null;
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
    this(value, origin, null, null);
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
    return new P4kSourced<>(null, P4kValueOrigin.ENCRYPTED, gap, null);
  }

  /**
   * Returns a value that is not usable as a whole.
   *
   * @param draft what could be read of it
   * @param gap why the rest could not
   * @param <T> the value type
   * @return a value of {@code null} that keeps the draft; the value once no hole is left
   */
  @NotNull
  public static <T> P4kSourced<T> partly(@NotNull P4kDraft<T> draft, @NotNull P4kGap gap) {
    return draft.holes().isEmpty()
        ? new P4kSourced<>(draft.value(), draft.origin())
        : new P4kSourced<>(null, P4kValueOrigin.ENCRYPTED, gap, draft);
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
   * @return the value or the draft with the stricter origin, another missing value unchanged
   */
  @NotNull
  public P4kSourced<T> and(@NotNull P4kValueOrigin other) {
    if (draft != null && gap != null) {
      return partly(new P4kDraft<>(draft.value(), draft.origin().and(other), draft.holes()), gap);
    }
    return value == null ? this : new P4kSourced<>(value, origin.and(other));
  }

  /**
   * Returns what could be read.
   *
   * @return the value, the draft's value without one, or {@code null}
   */
  @Nullable
  public T readable() {
    return draft == null ? value : draft.value();
  }

  /**
   * Converts the entries of a list, which keeps its origin or its gap and its holes.
   *
   * @param list the list
   * @param conversion converts an entry
   * @param <T> the entry type
   * @param <V> the converted type
   * @return the converted list, an entry without a value left as it is
   */
  @NotNull
  public static <T, V> P4kSourced<List<V>> mapEntries(
      @NotNull P4kSourced<List<T>> list, @NotNull Function<T, V> conversion) {
    List<T> read = list.readable();
    if (read == null) {
      return missing(list.gap == null ? P4kGap.UNSTATED : list.gap);
    }
    List<V> converted = new ArrayList<>(read.size());
    for (T entry : read) {
      converted.add(entry == null ? null : conversion.apply(entry));
    }
    List<V> entries = Collections.unmodifiableList(converted);
    return list.draft == null || list.gap == null
        ? new P4kSourced<>(entries, list.origin)
        : partly(new P4kDraft<>(entries, list.draft.origin(), list.draft.holes()), list.gap);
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
   * Whether the catalogue settles the fact: it gives the value, or the source leaves it out.
   *
   * @return {@code false} for a missing value the source states or may state
   */
  public boolean isConfirmed() {
    return gap == null || gap == P4kGap.UNSTATED;
  }

  /**
   * Whether a stored value outlives this one.
   *
   * @return {@code true} for a missing value the source states or may state
   */
  public boolean keepsStored() {
    return gap != null && gap.keepsStored();
  }

  /**
   * Returns the value a row holds once this one is mirrored onto it.
   *
   * @param stored the row's value
   * @return the stored value when it outlives this one, else this one
   */
  @Nullable
  public T after(@Nullable T stored) {
    return keepsStored() ? stored : value;
  }
}
