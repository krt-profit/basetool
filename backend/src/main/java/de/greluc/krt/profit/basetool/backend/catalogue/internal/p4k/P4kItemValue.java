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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the catalogue states about one component of an item, for a table that holds one row per
 * item.
 *
 * @param value the values, or {@code null} when the component states none
 * @param origin the strictest origin of the cells the values are read from (REQ-P4K-085)
 * @param unreadable the paths of the fields the catalogue states but the import cannot read; the
 *     value is not used while there is one
 * @param <V> the values
 */
public record P4kItemValue<V>(
    @Nullable V value,
    @NotNull P4kValueOrigin origin,
    @NotNull @Unmodifiable Set<String> unreadable) {

  /**
   * Copies the paths.
   *
   * @param value the values
   * @param origin the origin
   * @param unreadable the unreadable fields
   */
  public P4kItemValue {
    unreadable = Set.copyOf(unreadable);
  }
}
