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
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.OneToMany;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tells what the columns of an entity or of an entry of a stored list hold, as the mapping declares
 * them: how long a text and how large a number with a fixed scale may be. A value beyond that
 * counts as unreadable (REQ-P4K-003).
 */
final class P4kColumnLimits {

  private static final ClassValue<P4kColumnLimits> BY_TYPE =
      new ClassValue<>() {
        @Override
        protected P4kColumnLimits computeValue(@NotNull Class<?> type) {
          return new P4kColumnLimits(type);
        }
      };

  /** The place in a field name where the column name has an underscore. */
  private static final Pattern WORD_START = Pattern.compile("(?<=[a-z0-9])(?=[A-Z])");

  /** The limited columns by name. */
  private final Map<String, LimitedColumn> columns = new HashMap<>();

  /** The fields that hold an embedded value or the rows of a list. */
  private final List<Field> parts = new ArrayList<>();

  /** Whether a column holds a value. */
  @FunctionalInterface
  private interface Limit {
    boolean holds(@NotNull Object value);
  }

  /**
   * A column with a limit.
   *
   * @param name the column
   * @param field the field mapped to it
   * @param mandatory whether the column needs a value
   * @param limit what it holds
   */
  private record LimitedColumn(
      @NotNull String name, @NotNull Field field, boolean mandatory, @NotNull Limit limit) {

    private boolean holds(@Nullable Object value) {
      return value == null || limit.holds(value);
    }
  }

  /**
   * A value of a row its column does not hold.
   *
   * @param row the row
   * @param field the field that holds the value
   * @param column the column
   * @param mandatory whether the column needs a value
   */
  record Excess(
      @NotNull Object row, @NotNull Field field, @NotNull String column, boolean mandatory) {

    /** Leaves the value out of the row. */
    void leaveOut() {
      try {
        field.set(row, null);
      } catch (IllegalAccessException e) {
        throw new IllegalStateException(e);
      }
    }
  }

  private P4kColumnLimits(@NotNull Class<?> mapped) {
    for (Class<?> type = mapped; type != null; type = type.getSuperclass()) {
      for (Field field : type.getDeclaredFields()) {
        if (field.isAnnotationPresent(Embedded.class)
            || field.isAnnotationPresent(ElementCollection.class)
            || field.isAnnotationPresent(OneToMany.class)) {
          field.setAccessible(true);
          parts.add(field);
        }
        Column column = field.getAnnotation(Column.class);
        Limit limit =
            column == null || !column.columnDefinition().isEmpty() ? null : limit(field, column);
        if (limit != null) {
          field.setAccessible(true);
          String name = name(field, column);
          columns.put(name, new LimitedColumn(name, field, !column.nullable(), limit));
        }
      }
    }
  }

  /**
   * Returns the limits of the columns of an entity or an embeddable.
   *
   * @param type the mapped class
   * @return the limits
   */
  @NotNull
  static P4kColumnLimits of(@NotNull Class<?> type) {
    return BY_TYPE.get(type);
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
   * Whether every column of a row holds its value, those of its embedded values and of the rows of
   * its lists included.
   *
   * @param row an entity or an entry of a stored list
   * @return {@code false} when a text is too long or a number too large
   */
  static boolean isStorable(@NotNull Object row) {
    P4kColumnLimits limits = of(row.getClass());
    return limits.excesses(row).isEmpty()
        && limits.parts.stream()
            .map(part -> value(part, row))
            .allMatch(part ->
                switch (part) {
                  case null -> true;
                  case Collection<?> rows -> rows.stream().allMatch(P4kColumnLimits::isStorable);
                  default -> isStorable(part);
                });
  }

  /**
   * Turns a list with an entry its table does not hold into an unreadable one.
   *
   * @param entries the entries in their stored form
   * @param <T> the entry type
   * @return the list, {@link P4kGap#UNREADABLE} instead of one that cannot be stored whole
   */
  @NotNull
  static <T> P4kSourced<List<T>> fitEntries(@NotNull P4kSourced<List<T>> entries) {
    List<T> stated = entries.value();
    return stated == null || stated.stream().allMatch(P4kColumnLimits::isStorable)
        ? entries
        : P4kSourced.missing(P4kGap.UNREADABLE);
  }

  /**
   * Lists the values of a row its own columns do not hold, those of its embedded values included.
   *
   * @param row a row of the mapped class
   * @return the values that are too long or too large, by column name
   */
  @NotNull
  List<Excess> excesses(@NotNull Object row) {
    return Stream.concat(
            columns.values().stream()
                .filter(column -> !column.holds(value(column.field(), row)))
                .map(column -> new Excess(row, column.field(), column.name(), column.mandatory())),
            parts.stream()
                .filter(part -> part.isAnnotationPresent(Embedded.class))
                .map(part -> value(part, row))
                .filter(Objects::nonNull)
                .flatMap(part -> of(part.getClass()).excesses(part).stream()))
        .sorted(Comparator.comparing(Excess::column))
        .toList();
  }

  /**
   * Whether a column holds a value.
   *
   * @param column the column
   * @param value the value, or {@code null}
   * @return {@code false} for a text that is too long and a number that is too large
   */
  boolean holds(@NotNull String column, @Nullable Object value) {
    LimitedColumn limited = columns.get(column);
    return limited == null || limited.holds(value);
  }

  /**
   * Leaves out a value its column does not hold.
   *
   * @param column the column
   * @param value the value, or {@code null}
   * @param <V> the value type
   * @return the value, or {@code null} instead of one the column does not hold
   */
  @Nullable
  <V> V held(@NotNull String column, @Nullable V value) {
    return holds(column, value) ? value : null;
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

  @Nullable
  private static Object value(@NotNull Field field, @NotNull Object row) {
    try {
      return field.get(row);
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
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
