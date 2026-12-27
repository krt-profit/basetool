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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The parts of the part dialog with one column per value any of them states (REQ-LOADOUT-028).
 *
 * @param columns the message keys of the value columns
 * @param rows the parts in the order the catalogue offers them
 */
public record PartTable(
    @NotNull @Unmodifiable List<String> columns, @NotNull @Unmodifiable List<Row> rows) {

  /**
   * Copies the lists.
   *
   * @param columns the message keys of the value columns
   * @param rows the parts
   */
  public PartTable {
    columns = List.copyOf(columns);
    rows = List.copyOf(rows);
  }

  /**
   * One part.
   *
   * @param candidate the part with its marks
   * @param name its name in the page's language
   * @param values its values by the message key of their column
   */
  public record Row(
      @NotNull LoadoutCandidateDto candidate,
      @NotNull String name,
      @NotNull @Unmodifiable Map<String, RowValue> values) {

    /**
     * Copies the values.
     *
     * @param candidate the part with its marks
     * @param name its name
     * @param values its values by column
     */
    public Row {
      values = Map.copyOf(values);
    }

    /**
     * Returns the value of a column.
     *
     * @param column the message key of the column
     * @return the value, or {@code null} when the part states none
     */
    public @Nullable RowValue value(@NotNull String column) {
      return values.get(column);
    }

    /**
     * Tells whether nobody has checked that the slot takes the part.
     *
     * @return {@code true} for an unverified fit
     */
    public boolean unverified() {
      return candidate.verdict() == LoadoutFitVerdict.UNVERIFIED;
    }
  }
}
