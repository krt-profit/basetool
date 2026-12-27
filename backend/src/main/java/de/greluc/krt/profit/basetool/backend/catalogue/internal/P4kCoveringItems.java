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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The items whose rows cover one listed item (REQ-P4K-054), each with the origin of the coverage.
 *
 * @param items the items by the GUID of the record they belong to, the smallest first
 */
record P4kCoveringItems(@NotNull @Unmodifiable List<P4kSourced<GameItem>> items) {

  /** The items covering a record no row covers. */
  static final P4kCoveringItems NONE = new P4kCoveringItems(List.of());

  /**
   * Copies the items.
   *
   * @param items the items
   */
  P4kCoveringItems {
    items = List.copyOf(items);
  }

  /**
   * Picks the item a blueprint of the covered one goes to: a hidden item only when every one is
   * hidden, then one the blueprint is linked to, then one another blueprint of the covered item is
   * linked to, then the first.
   *
   * @param own the items the blueprint's stored rows are linked to
   * @param related the items the stored blueprints of the covered item are linked to
   * @param hidden whether members do not see an item after the run
   * @return the item, or {@code null} when no row covers the record
   */
  @Nullable
  P4kSourced<GameItem> pick(
      @NotNull Collection<GameItem> own,
      @NotNull Collection<GameItem> related,
      @NotNull Predicate<GameItem> hidden) {
    List<P4kSourced<GameItem>> visible =
        items.stream().filter(item -> !hidden.test(Objects.requireNonNull(item.value()))).toList();
    List<P4kSourced<GameItem>> choice = visible.isEmpty() ? items : visible;
    return Stream.of(own, related)
        .flatMap(linked -> choice.stream().filter(item -> linked.contains(item.value())))
        .findFirst()
        .orElseGet(() -> choice.isEmpty() ? null : choice.getFirst());
  }
}
