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

import org.jetbrains.annotations.NotNull;

/**
 * The identity of a text of the loaner matrix: its kind and its wording as the article writes it
 * (REQ-HANGAR-027).
 *
 * @param kind the cell the text comes from
 * @param text the text as the article writes it
 */
record LoanerTextKey(@NotNull LoanerTextKind kind, @NotNull String text) {

  /**
   * Reads the key of a stored text.
   *
   * @param text the stored text
   * @return its key
   */
  static @NotNull LoanerTextKey of(@NotNull LoanerMatrixText text) {
    return new LoanerTextKey(text.getKind(), text.getText());
  }
}
