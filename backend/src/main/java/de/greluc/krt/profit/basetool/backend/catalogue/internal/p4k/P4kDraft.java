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
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A list or a part of a record that is only usable as a whole and has places without a usable
 * value. A correction finds its entry here, and the last hole it fills makes the draft a value
 * (REQ-P4K-092).
 *
 * @param value what could be read, {@code null} in the holes
 * @param origin the origin of what could be read
 * @param holes the places, by component name and list index such as {@code [2].amount}
 * @param <T> the type of the whole
 */
public record P4kDraft<T>(
    @NotNull T value, @NotNull P4kValueOrigin origin, @NotNull @Unmodifiable Set<String> holes) {

  /** What opens a list index. */
  private static final char INDEX = '[';

  /** What closes a list index. */
  private static final char INDEX_END = ']';

  /** What separates a component from what holds it. */
  private static final char COMPONENT = '.';

  /**
   * Keeps an unmodifiable copy of the holes.
   *
   * @param value the value
   * @param origin the origin
   * @param holes the holes
   */
  public P4kDraft {
    holes = Set.copyOf(holes);
  }

  /**
   * Fills a place and everything below it.
   *
   * @param place the place, empty for the whole draft
   * @return the holes that are left
   */
  @NotNull
  @Unmodifiable
  public Set<String> holesWithout(@NotNull String place) {
    return holes.stream()
        .filter(hole -> !isWithin(hole, place))
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Takes an entry out of a list, so the later ones move up.
   *
   * @param place the entry's place, which ends with its index
   * @return the holes that are left, at their new places
   */
  @NotNull
  @Unmodifiable
  public Set<String> holesWithoutEntry(@NotNull String place) {
    int open = place.lastIndexOf(INDEX);
    String list = place.substring(0, open + 1);
    int removed = Integer.parseInt(place, open + 1, place.length() - 1, 10);
    return holesWithout(place).stream()
        .map(hole -> hole.startsWith(list) ? movedUp(hole, list.length(), removed) : hole)
        .collect(Collectors.toUnmodifiableSet());
  }

  @NotNull
  private static String movedUp(@NotNull String hole, int from, int removed) {
    int to = hole.indexOf(INDEX_END, from);
    int index = Integer.parseInt(hole, from, to, 10);
    return index < removed ? hole : hole.substring(0, from) + (index - 1) + hole.substring(to);
  }

  private static boolean isWithin(@NotNull String hole, @NotNull String place) {
    return place.isEmpty()
        || hole.equals(place)
        || hole.startsWith(place + COMPONENT)
        || hole.startsWith(place + INDEX);
  }
}
