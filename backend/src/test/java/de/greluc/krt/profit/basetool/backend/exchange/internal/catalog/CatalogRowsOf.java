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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** Reads the rows of one variant from a catalogue row source as the variant's DTO type. */
final class CatalogRowsOf {

  private CatalogRowsOf() {}

  /**
   * Builds the rows of the given variant and casts each to the variant's DTO type.
   *
   * @param source the row source under test
   * @param variant the variant to build
   * @param type the DTO type every row of the variant has
   * @param <T> the DTO type
   * @return the rows in the order the source built them
   * @throws ClassCastException when a row is not of the given type
   */
  static <T> @NotNull List<T> rowsOf(
      @NotNull ExchangeCatalogRowSource source,
      @NotNull ExchangeCatalogVariant variant,
      @NotNull Class<T> type) {
    List<T> rows = new ArrayList<>();
    for (ExchangeCatalogRow row : source.rows(variant)) {
      rows.add(type.cast(row));
    }
    return rows;
  }
}
