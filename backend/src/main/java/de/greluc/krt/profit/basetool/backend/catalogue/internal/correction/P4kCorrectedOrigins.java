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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides the origin of what a correction states (REQ-P4K-085, REQ-P4K-092). Only the export
 * attests an origin, so one in the corrected value counts for nothing: a part keeps the origin of
 * the part it replaces, and what the export does not give is {@link P4kValueOrigin#ENCRYPTED}.
 */
final class P4kCorrectedOrigins {

  /** The component with the strictest origin of a part's own values. */
  static final String ORIGIN = "origin";

  /** Non-instantiable holder of static helpers. */
  private P4kCorrectedOrigins() {}

  /**
   * Gives a corrected value the origins of the value it replaces.
   *
   * @param value the corrected value, or {@code null}
   * @param raw the value it replaces, or {@code null}
   * @return {@code raw} when both differ in their origins only; else the corrected value, whose
   *     parts have the origin of their counterpart, or {@link P4kValueOrigin#ENCRYPTED} without one
   *     and for a part that states a value its counterpart lacks
   */
  @Nullable
  static Object carry(@Nullable Object value, @Nullable Object raw) {
    return switch (value) {
      case null -> null;
      case P4kSourced<?> sourced -> sourced(sourced, raw instanceof P4kSourced<?> s ? s : null);
      case Record part -> part(part, part.getClass().isInstance(raw) ? (Record) raw : null);
      case List<?> list -> entries(list, raw instanceof List<?> rawList ? rawList : List.of());
      default -> value;
    };
  }

  /**
   * Whether a corrected value states something the export does not, so the origin of what encloses
   * it no longer covers it.
   *
   * @param carried the corrected value as {@link #carry} returns it
   * @param raw the value it replaces
   * @param sourced whether a {@link P4kSourced} holds the value itself
   * @return {@code true} for a value where the export has none, for a replaced part without an
   *     origin of its own, and for one that lost its origin
   */
  static boolean uncovered(@Nullable Object carried, @Nullable Object raw, boolean sourced) {
    if (carried == null || carried.equals(raw)) {
      return false;
    }
    if (raw == null) {
      return true;
    }
    if (!(carried instanceof Record part)) {
      return false;
    }
    if (hasOrigin(part)) {
      return !Objects.equals(origin(part), origin((Record) raw));
    }
    return !sourced || fills(part, (Record) raw);
  }

  /**
   * Whether a part states the strictest origin of its own values.
   *
   * @param part the part
   * @return {@code true} when it has the component {@value #ORIGIN}
   */
  static boolean hasOrigin(@NotNull Record part) {
    return Stream.of(part.getClass().getRecordComponents())
        .anyMatch(component -> isOrigin(component) && component.getName().equals(ORIGIN));
  }

  @Nullable
  private static Object origin(@NotNull Record part) {
    return P4kRecordPaths.get(part, P4kRecordPaths.component(part.getClass(), ORIGIN));
  }

  private static boolean isOrigin(@NotNull RecordComponent component) {
    return component.getType() == P4kValueOrigin.class;
  }

  @NotNull
  private static P4kSourced<?> sourced(
      @NotNull P4kSourced<?> sourced, @Nullable P4kSourced<?> raw) {
    Object rawValue = raw == null ? null : raw.value();
    Object value = carry(sourced.value(), rawValue);
    if (raw != null
        && Objects.equals(value, rawValue)
        && (value != null || sourced.gap() == raw.gap())) {
      return raw;
    }
    return raw == null || uncovered(value, rawValue, true)
        ? P4kSourced.of(value, P4kValueOrigin.ENCRYPTED)
        : P4kSourced.of(value, raw.origin());
  }

  /**
   * Gives each entry the origins of an equal entry of the replaced list, since the position of one
   * the correction changed or moved tells nothing about its origin.
   *
   * @param list the corrected list
   * @param raw the replaced list
   * @return the entries in the corrected order
   */
  @NotNull
  private static List<Object> entries(@NotNull List<?> list, @NotNull List<?> raw) {
    List<Object> entries = new ArrayList<>(list.size());
    for (Object entry : list) {
      entries.add(
          raw.stream()
              .filter(Objects::nonNull)
              .filter(other -> other.equals(carry(entry, other)))
              .map(Object.class::cast)
              .findFirst()
              .orElseGet(() -> carry(entry, null)));
    }
    return Collections.unmodifiableList(entries);
  }

  @NotNull
  private static Record part(@NotNull Record part, @Nullable Record raw) {
    Map<String, Object> values = new HashMap<>();
    boolean same = raw != null;
    for (RecordComponent component : part.getClass().getRecordComponents()) {
      if (!isOrigin(component)) {
        Object rawValue = raw == null ? null : P4kRecordPaths.get(raw, component);
        Object value = value(P4kRecordPaths.get(part, component), rawValue, component);
        values.put(component.getName(), value);
        same &= Objects.equals(value, rawValue);
      }
    }
    if (same) {
      return Objects.requireNonNull(raw);
    }
    Record carried = P4kRecordPaths.with(part, values);
    Record covering = raw != null && !fills(carried, raw) ? raw : null;
    Map<String, Object> origins = new HashMap<>();
    for (RecordComponent component : part.getClass().getRecordComponents()) {
      if (isOrigin(component)) {
        origins.put(
            component.getName(),
            covering == null ? P4kValueOrigin.ENCRYPTED : P4kRecordPaths.get(covering, component));
      }
    }
    return P4kRecordPaths.with(carried, origins);
  }

  /**
   * Carries the origins into one component; a sourced one the correction leaves out stays as the
   * export states it.
   *
   * @param value the corrected component
   * @param raw the replaced one
   * @param component the component
   * @return the component's value
   */
  @Nullable
  private static Object value(
      @Nullable Object value, @Nullable Object raw, @NotNull RecordComponent component) {
    if (value == null && component.getType() == P4kSourced.class) {
      return raw == null ? P4kSourced.absent() : raw;
    }
    return carry(value, raw);
  }

  /**
   * Whether a part states a value its counterpart lacks, or another part or list the origin of the
   * counterpart covered.
   *
   * @param part the part
   * @param raw its counterpart
   * @return {@code true} when one of its components does
   */
  private static boolean fills(@NotNull Record part, @NotNull Record raw) {
    return Stream.of(part.getClass().getRecordComponents())
        .filter(component -> !isOrigin(component))
        .anyMatch(component ->
            fills(P4kRecordPaths.get(part, component), P4kRecordPaths.get(raw, component)));
  }

  private static boolean fills(@Nullable Object value, @Nullable Object raw) {
    if (value == null || value.equals(raw) || value instanceof P4kSourced<?>) {
      return false;
    }
    return raw == null
        || value instanceof List<?>
        || (value instanceof Record part && !hasOrigin(part));
  }
}
