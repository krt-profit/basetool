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
import org.jetbrains.annotations.Unmodifiable;

/**
 * One body row of the article's loaner table as plain text, as the article writes it
 * (REQ-HANGAR-022).
 *
 * @param shipText the ship cell's text, at most 200 characters
 * @param loanerTexts the loaner cell's items in their order, each at most 200 characters
 * @param marked whether a cell of the row sets a text colour of its own (the article's red mark)
 */
public record LoanerMatrixRowText(
    @NotNull String shipText, @NotNull @Unmodifiable List<String> loanerTexts, boolean marked) {

  /**
   * Copies the loaner list so the row stays immutable.
   *
   * @param shipText the ship cell's text
   * @param loanerTexts the loaner cell's items in their order
   * @param marked whether a cell of the row sets a text colour of its own
   */
  public LoanerMatrixRowText {
    loanerTexts = List.copyOf(loanerTexts);
  }
}
