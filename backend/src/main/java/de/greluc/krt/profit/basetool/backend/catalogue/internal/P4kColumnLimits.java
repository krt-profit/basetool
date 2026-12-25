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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import jakarta.persistence.Column;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tells what the columns of an entity hold, as its mapping declares them: how long a text and how
 * large a number with a fixed scale may be. A value beyond that counts as unreadable (REQ-P4K-003).
 */
final class P4kColumnLimits {

  private static final ClassValue<P4kColumnLimits> BY_ENTITY =
      new ClassValue<>() {
        @Override
        protected P4kColumnLimits computeValue(@NotNull Class<?> entity) {
          return new P4kColumnLimits(entity);
        }
      };

  /** The place in a field name where the column name has an underscore. */
  private static final Pattern WORD_START = Pattern.compile("(?<=[a-z0-9])(?=[A-Z])");

  /** What each limited column holds. */
  private final Map<String, Limit> limits = new HashMap<>();

  /** Whether a column holds a value. */
  @FunctionalInterface
  private interface Limit {
    boolean holds(@NotNull Object value);
  }

  private P4kColumnLimits(@NotNull Class<?> entity) {
    for (Class<?> type = entity; type != null; type = type.getSuperclass()) {
      for (Field field : type.getDeclaredFields()) {
        Column column = field.getAnnotation(Column.class);
        if (column != null && column.columnDefinition().isEmpty()) {
          Limit limit = limit(field, column);
          if (limit != null) {
            limits.put(name(field, column), limit);
          }
        }
      }
    }
  }

  /**
   * Returns the limits of an entity's columns.
   *
   * @param entity the entity class
   * @return the limits
   */
  @NotNull
  static P4kColumnLimits of(@NotNull Class<?> entity) {
    return BY_ENTITY.get(entity);
  }

  /**
   * Returns the limits of the columns a kind is imported into.
   *
   * @param kind the kind
   * @return the limits
   */
  @NotNull
  static P4kColumnLimits of(@NotNull P4kKind kind) {
    return of(P4kSweepTarget.of(kind).getEntity());
  }

  /**
   * Whether a column holds a value.
   *
   * @param column the column
   * @param value the value, or {@code null}
   * @return {@code false} for a text that is too long and a number that is too large
   */
  boolean holds(@NotNull String column, @Nullable Object value) {
    Limit limit = limits.get(column);
    return limit == null || value == null || limit.holds(value);
  }

  /**
   * Turns a value its column does not hold into an unreadable one.
   *
   * @param column the column
   * @param value the value
   * @param <V> the value type
   * @return the value, {@link P4kGap#UNREADABLE} instead of one the column does not hold
   */
  @NotNull
  <V> P4kSourced<V> fit(@NotNull String column, @NotNull P4kSourced<V> value) {
    return holds(column, value.value()) ? value : P4kSourced.missing(P4kGap.UNREADABLE);
  }

  @NotNull
  private static String name(@NotNull Field field, @NotNull Column column) {
    return column.name().isEmpty()
        ? WORD_START.matcher(field.getName()).replaceAll("_").toLowerCase(Locale.ROOT)
        : column.name();
  }

  @Nullable
  private static Limit limit(@NotNull Field field, @NotNull Column column) {
    if (field.getType() == String.class) {
      return value ->
          !(value instanceof String text)
              || text.codePointCount(0, text.length()) <= column.length();
    }
    if (column.precision() == 0) {
      return null;
    }
    BigDecimal bound = BigDecimal.TEN.pow(column.precision() - column.scale());
    return value ->
        !(value instanceof Number number)
            || new BigDecimal(number.toString())
                    .setScale(column.scale(), RoundingMode.HALF_UP)
                    .abs()
                    .compareTo(bound)
                < 0;
  }
}
