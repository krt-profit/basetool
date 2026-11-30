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
 * One granting type of the tab „Paare" with its pairs (REQ-HANGAR-040).
 *
 * @param shipType the granting type
 * @param effectiveLoaners how many of its pairs grant now, „n Loaner wirksam"
 * @param flagged whether a pair of it is flagged, „Hinweis"
 * @param pairs its pairs by the loaner's name
 */
public record LoanerGrantingTypeDto(
    @NotNull LoanerTypeDto shipType,
    int effectiveLoaners,
    boolean flagged,
    @NotNull @Unmodifiable List<LoanerPairDto> pairs) {

  /**
   * Copies the pairs so the type stays immutable.
   *
   * @param shipType the granting type
   * @param effectiveLoaners how many of its pairs grant now
   * @param flagged whether a pair of it is flagged
   * @param pairs its pairs
   */
  public LoanerGrantingTypeDto {
    pairs = List.copyOf(pairs);
  }
}
