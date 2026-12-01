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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The loaner matrix as the exchange answers it (REQ-XCH-059), the same for every member: no source
 * per pair, no stamp and no raw article text. Both lists are grouped by granting ship type and
 * sorted by its name, and empty before the first applied revision.
 *
 * @param items the pairs the Basetool grants, as members see them on {@code /ship-data}
 * @param possibleLoaners every resolved pair of the applied revision, CCU Game's reading of the
 *     article, for recognising loaner entries in third-party exports
 */
public record ExchangeLoanerMatrixDto(
    @NotNull @Unmodifiable List<ExchangeLoanerMatrixEntryDto> items,
    @NotNull @Unmodifiable List<ExchangeLoanerMatrixEntryDto> possibleLoaners) {

  /**
   * Copies both lists, so the matrix is immutable.
   *
   * @param items the pairs the Basetool grants
   * @param possibleLoaners every resolved pair of the applied revision
   */
  public ExchangeLoanerMatrixDto {
    items = List.copyOf(items);
    possibleLoaners = List.copyOf(possibleLoaners);
  }
}
