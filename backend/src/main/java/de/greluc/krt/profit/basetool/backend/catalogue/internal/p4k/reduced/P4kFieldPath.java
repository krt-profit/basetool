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

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.JsonNode;

/**
 * The path of a field in a component row: the fields of objects and the places in arrays that lead
 * to it.
 *
 * @param steps the steps from the row
 */
record P4kFieldPath(@NotNull @Unmodifiable List<Step> steps) {

  /** Copies the steps. */
  P4kFieldPath {
    steps = List.copyOf(steps);
  }

  /** One step of a path. */
  sealed interface Step {

    /**
     * Takes the step.
     *
     * @param container the value the step starts from
     * @return the node it leads to, or {@code null} when the container has another shape or nothing
     *     there
     */
    @Nullable
    JsonNode from(@NotNull JsonNode container);

    /**
     * Names the step in a report.
     *
     * @return the field's name or the element's place
     */
    @NotNull
    String text();
  }

  /**
   * A field of an object.
   *
   * @param name its name
   */
  record Field(@NotNull String name) implements Step {

    @Nullable
    @Override
    public JsonNode from(@NotNull JsonNode container) {
      return container.isObject() ? container.get(name) : null;
    }

    @NotNull
    @Override
    public String text() {
      return name;
    }
  }

  /**
   * An element of an array.
   *
   * @param place its zero-based place
   */
  record Element(int place) implements Step {

    @Nullable
    @Override
    public JsonNode from(@NotNull JsonNode container) {
      return container.isArray() && place >= 0 && place < container.size()
          ? container.get(place)
          : null;
    }

    @NotNull
    @Override
    public String text() {
      return Integer.toString(place);
    }
  }

  /**
   * Builds a path through objects.
   *
   * @param names the names of the fields
   * @return the path
   */
  @NotNull
  static P4kFieldPath of(@NotNull String... names) {
    return new P4kFieldPath(Stream.<String>of(names).<Step>map(Field::new).toList());
  }

  /**
   * Extends the path by an element of the array it leads to.
   *
   * @param place the element's zero-based place
   * @return the longer path
   */
  @NotNull
  P4kFieldPath at(int place) {
    return plus(Stream.of(new Element(place)));
  }

  /**
   * Extends the path by fields of the object it leads to.
   *
   * @param names the names of the fields
   * @return the longer path
   */
  @NotNull
  P4kFieldPath then(@NotNull String... names) {
    return plus(of(names).steps.stream());
  }

  /**
   * Shortens the path to its first steps.
   *
   * @param length the number of steps
   * @return the shorter path
   */
  @NotNull
  P4kFieldPath first(int length) {
    return new P4kFieldPath(steps.subList(0, length));
  }

  /**
   * Writes the path for a report.
   *
   * @return the steps joined by a dot
   */
  @NotNull
  String text() {
    return steps.stream().map(Step::text).collect(Collectors.joining("."));
  }

  @NotNull
  private P4kFieldPath plus(@NotNull Stream<? extends Step> more) {
    return new P4kFieldPath(Stream.<Step>concat(steps.stream(), more).toList());
  }
}
