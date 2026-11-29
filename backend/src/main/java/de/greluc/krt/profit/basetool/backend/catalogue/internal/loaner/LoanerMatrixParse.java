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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** What {@link LoanerMatrixParser} made of an article body: its rows, or why it was refused. */
public sealed interface LoanerMatrixParse {

  /**
   * A body of the accepted shape.
   *
   * @param stamp the "Last Updated" line as plain text, or {@code null} when the body has none
   * @param rows the table's body rows in their order, between 1 and 200
   */
  record Parsed(@Nullable String stamp, @NotNull @Unmodifiable List<LoanerMatrixRowText> rows)
      implements LoanerMatrixParse {

    /**
     * Copies the rows so the result stays immutable.
     *
     * @param stamp the "Last Updated" line, or {@code null}
     * @param rows the table's body rows in their order
     */
    public Parsed {
      rows = List.copyOf(rows);
    }
  }

  /**
   * A body the read refuses; nothing of it is kept.
   *
   * @param reason the first shape rule the body broke
   */
  record Reshaped(@NotNull LoanerMatrixReshape reason) implements LoanerMatrixParse {}
}
