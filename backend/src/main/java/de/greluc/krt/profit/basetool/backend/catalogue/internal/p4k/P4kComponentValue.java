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
 * What the catalogue states about one component of an item or ship.
 *
 * @param value the values, or {@code null} when the component states none
 * @param origin the strictest origin of the cells the values are read from (REQ-P4K-085)
 * @param unreadable the paths of the fields the catalogue states but the import cannot read; the
 *     value is not used while there is one
 * @param untold whether the component lacks a field, so that the value is not used either
 * @param <V> the values
 */
public record P4kComponentValue<V>(
    @Nullable V value,
    @NotNull P4kValueOrigin origin,
    @NotNull @Unmodifiable Set<String> unreadable,
    boolean untold) {

  /**
   * Copies the paths.
   *
   * @param value the values
   * @param origin the origin
   * @param unreadable the unreadable fields
   * @param untold whether the component lacks a field
   */
  public P4kComponentValue {
    unreadable = Set.copyOf(unreadable);
  }

  /**
   * States a component that lacks no field.
   *
   * @param value the values
   * @param origin the origin
   * @param unreadable the unreadable fields
   */
  public P4kComponentValue(
      @Nullable V value, @NotNull P4kValueOrigin origin, @NotNull Set<String> unreadable) {
    this(value, origin, unreadable, false);
  }

  /**
   * Whether a stored value outlives this one.
   *
   * @return {@code true} while a field cannot be read or is lacking
   */
  public boolean keepsStored() {
    return untold || !unreadable.isEmpty();
  }
}
