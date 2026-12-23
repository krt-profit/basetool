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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kComponentValue;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads the fields of one component row by their path, gathering the strictest origin of the cells
 * the stated values are read from and the paths it cannot read. A cell in the state {@code absent}
 * or {@code null} anywhere on a path states no value; a field the row lacks, a cell in another
 * state and a value of another type cannot be read. A number in a path is the place of an array's
 * element.
 */
final class P4kReducedFields {

  /** The row. */
  private final JsonNode row;

  /** The strictest origin of the stated values read so far. */
  private P4kValueOrigin origin = P4kValueOrigin.UNENCRYPTED;

  /** The paths of the stated fields that could not be read. */
  private final Set<String> unreadable = new HashSet<>();

  /**
   * Binds the reader to a row.
   *
   * @param row the row
   */
  P4kReducedFields(@NotNull JsonNode row) {
    this.row = row;
  }

  /**
   * Reads a finite number.
   *
   * @param path the field's path
   * @return the number, or {@code null} when it is not stated or cannot be read
   */
  @Nullable
  Double number(@NotNull String... path) {
    return read(P4kReducedCells::number, path);
  }

  /**
   * Reads a text.
   *
   * @param path the field's path
   * @return the text, or {@code null} when it is not stated or cannot be read
   */
  @Nullable
  String text(@NotNull String... path) {
    return read(P4kReducedCells::text, path);
  }

  /**
   * Reads a whole number.
   *
   * @param path the field's path
   * @return the number, or {@code null} when it is not stated or cannot be read
   */
  @Nullable
  Integer integer(@NotNull String... path) {
    return read(P4kReducedCells::integer, path);
  }

  /**
   * Reads a flag.
   *
   * @param path the field's path
   * @return the flag, or {@code null} when it is not stated or cannot be read
   */
  @Nullable
  Boolean flag(@NotNull String... path) {
    return read(P4kReducedCells::bool, path);
  }

  /**
   * Counts the elements of an array.
   *
   * @param path the array's path
   * @return the number of elements, or {@code null} when the array is not stated or cannot be read
   */
  @Nullable
  Integer size(@NotNull String... path) {
    return read(
        node -> {
          JsonNode array = P4kReducedCells.value(node);
          return array.isArray() ? array.size() : null;
        },
        path);
  }

  /**
   * Reads one amount per damage type.
   *
   * @param path the path of the object holding the six types
   * @return the damage, or {@code null} when no type is stated or readable
   */
  @Nullable
  DamageByType damage(@NotNull String... path) {
    DamageByType damage =
        new DamageByType(
            number(under(path, "physical")),
            number(under(path, "energy")),
            number(under(path, "distortion")),
            number(under(path, "thermal")),
            number(under(path, "biochemical")),
            number(under(path, "stun")));
    return damage.sum() == null ? null : damage;
  }

  /**
   * Marks a field as stated but not readable.
   *
   * @param path the field's path
   */
  void refuse(@NotNull String... path) {
    unreadable.add(String.join(".", path));
  }

  /**
   * Completes the reading.
   *
   * @param value the values read, or {@code null} when none is stated
   * @param <V> the values
   * @return the values with their origin and the unreadable fields
   */
  @NotNull
  <V> P4kComponentValue<V> reading(@Nullable V value) {
    return new P4kComponentValue<>(value, origin, unreadable);
  }

  /**
   * Whether any of the values is stated.
   *
   * @param values the values
   * @return {@code true} when one is not {@code null}
   */
  static boolean anyStated(@Nullable Object... values) {
    return Stream.of(values).anyMatch(Objects::nonNull);
  }

  /**
   * Walks to a field and reads it.
   *
   * @param reader reads the value of the field's node, {@code null} for one of another type
   * @param path the field's path
   * @param <T> the value type
   * @return the value, or {@code null} when it is not stated or cannot be read
   */
  @Nullable
  private <T> T read(@NotNull Function<JsonNode, @Nullable T> reader, @NotNull String... path) {
    JsonNode node = row;
    P4kValueOrigin walked = P4kValueOrigin.UNENCRYPTED;
    for (int depth = 0; depth < path.length; depth++) {
      node = step(P4kReducedCells.value(node), path[depth]);
      if (node == null) {
        refuse(Arrays.copyOf(path, depth + 1));
        return null;
      }
      if (P4kReducedCells.isUnstated(node)) {
        return null;
      }
      if (P4kReducedCells.isCell(node)) {
        walked = walked.and(P4kReducedCells.origin(node));
      }
    }
    T value = reader.apply(node);
    if (value == null) {
      refuse(path);
      return null;
    }
    origin = origin.and(walked);
    return value;
  }

  @Nullable
  private static JsonNode step(@NotNull JsonNode container, @NotNull String segment) {
    return container.isArray() ? container.get(Integer.parseInt(segment)) : container.get(segment);
  }

  private static String[] under(@NotNull String[] path, @NotNull String field) {
    String[] extended = Arrays.copyOf(path, path.length + 1);
    extended[path.length] = field;
    return extended;
  }
}
