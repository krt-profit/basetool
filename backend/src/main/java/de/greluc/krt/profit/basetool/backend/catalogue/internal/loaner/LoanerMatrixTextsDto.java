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
 * The tab „Texte" of the page „Loaner-Matrix": every text with its mapping and the counts per state
 * (REQ-HANGAR-029).
 *
 * @param revisionCount how many revisions are kept, for the tab „Revisionen"
 * @param pairTypeCount how many granting types the tab „Paare" lists
 * @param counts the texts per state
 * @param texts every text, ship texts first, each kind by text
 */
public record LoanerMatrixTextsDto(
    long revisionCount,
    long pairTypeCount,
    @NotNull LoanerTextCountsDto counts,
    @NotNull @Unmodifiable List<LoanerMatrixTextDto> texts) {

  /**
   * Copies the texts so the tab stays immutable.
   *
   * @param revisionCount how many revisions are kept
   * @param pairTypeCount how many granting types the tab „Paare" lists
   * @param counts the texts per state
   * @param texts every text
   */
  public LoanerMatrixTextsDto {
    texts = List.copyOf(texts);
  }
}
