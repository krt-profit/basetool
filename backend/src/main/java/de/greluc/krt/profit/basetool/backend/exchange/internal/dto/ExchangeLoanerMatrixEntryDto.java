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
 * One granting ship type of the exchange's loaner matrix with its loaner types (REQ-XCH-059).
 *
 * @param shipType the granting ship type, with its id as {@code bt}
 * @param loaners its loaner types, sorted by name, never empty
 */
public record ExchangeLoanerMatrixEntryDto(
    @NotNull ExchangeItemRefDto shipType, @NotNull @Unmodifiable List<ExchangeItemRefDto> loaners) {

  /**
   * Copies the loaner types, so the entry is immutable.
   *
   * @param shipType the granting ship type
   * @param loaners its loaner types
   */
  public ExchangeLoanerMatrixEntryDto {
    loaners = List.copyOf(loaners);
  }
}
