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
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Whether some stored items were {@linkplain GameItem#isSelectable() selectable} before a write
 * changes them.
 *
 * @param items the items as they were
 */
record ItemSelectability(@NotNull @Unmodifiable List<Observed> items) {

  /**
   * Notes the items before the write.
   *
   * @param items the stored items
   * @return what they were
   */
  static @NotNull ItemSelectability of(GameItem... items) {
    return new ItemSelectability(
        Arrays.stream(items).map(item -> new Observed(item, item.isSelectable())).toList());
  }

  /**
   * Tells which items the write changed.
   *
   * @return the ids of the items that are selectable now and were not, or the other way round
   */
  @NotNull
  @Unmodifiable
  Set<UUID> changed() {
    return items.stream()
        .filter(observed -> observed.item().isSelectable() != observed.selectable())
        .map(observed -> observed.item().getId())
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * An item with what it was.
   *
   * @param item the managed item
   * @param selectable whether a new reference could take it
   */
  record Observed(@NotNull GameItem item, boolean selectable) {}
}
