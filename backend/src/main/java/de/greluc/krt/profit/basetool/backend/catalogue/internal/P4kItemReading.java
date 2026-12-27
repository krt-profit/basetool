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

import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a catalogue item says about the value a {@link P4kItemRowReconciler} keeps one row of: a
 * value its row holds, no value, which removes its row, or a value the import cannot read, which
 * keeps its row and may give an item without one its first.
 *
 * @param <V> the value type
 */
sealed interface P4kItemReading<V> {

  /**
   * The item states a value, which its row holds.
   *
   * @param value the value
   * @param <V> the value type
   */
  record Stated<V>(@NotNull V value) implements P4kItemReading<V> {}

  /**
   * The item states no value, which removes its row.
   *
   * @param <V> the value type
   */
  record None<V>() implements P4kItemReading<V> {}

  /**
   * The item's value cannot be read, which keeps its row.
   *
   * @param unreadableFields the catalogue fields every run reports as unknown values of the item;
   *     empty when the item's value is unknown without being reported
   * @param first what an item without a row stores, unattested, or {@code null} for nothing
   * @param <V> the value type
   */
  record Unknown<V>(@NotNull @Unmodifiable Set<String> unreadableFields, @Nullable V first)
      implements P4kItemReading<V> {

    /**
     * Copies the fields.
     *
     * @param unreadableFields the catalogue fields reported as unknown values of the item
     * @param first what an item without a row stores
     */
    public Unknown {
      unreadableFields = Set.copyOf(unreadableFields);
    }

    /**
     * States an unreadable value that leaves an item without a row as it is.
     *
     * @param unreadableFields the catalogue fields reported as unknown values of the item
     */
    Unknown(@NotNull Set<String> unreadableFields) {
      this(unreadableFields, null);
    }
  }
}
