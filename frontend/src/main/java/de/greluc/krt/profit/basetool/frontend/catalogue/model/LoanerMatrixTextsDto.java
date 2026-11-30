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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;

/**
 * Frontend mirror of the tab „Texte" of the page „Loaner-Matrix" (REQ-HANGAR-029).
 *
 * @param revisionCount how many revisions are kept, for the tab „Revisionen"
 * @param pairTypeCount how many granting types the tab „Paare" lists
 * @param counts the texts per state
 * @param texts every text, ship texts first, each kind by text
 */
@DtoMirror
public record LoanerMatrixTextsDto(
    long revisionCount,
    long pairTypeCount,
    LoanerTextCountsDto counts,
    List<LoanerMatrixTextDto> texts) {

  /** The tab shown when the backend is unreachable: no text. */
  public static final LoanerMatrixTextsDto EMPTY =
      new LoanerMatrixTextsDto(0, 0, LoanerTextCountsDto.NONE, List.of());
}
