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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A row of a table that holds one set of catalogue values per item, written by the P4K import only.
 *
 * @param <V> the values the row holds
 */
public interface GameItemValueRow<V> {

  /**
   * Returns the item the values belong to.
   *
   * @return the item's id, the row's key
   */
  @NotNull
  UUID getGameItemId();

  /**
   * Returns the values the catalogue states.
   *
   * @return the values, at least one of them stated
   */
  @NotNull
  V getValues();

  /**
   * Returns the origin of the values.
   *
   * @return the strictest origin of the cells the values were read from, or {@code null} for a row
   *     the last APPLY did not confirm (REQ-P4K-085)
   */
  @Nullable
  P4kValueOrigin getP4kValueOrigin();
}
