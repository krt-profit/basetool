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
 * Frontend mirror of the tab „Paare" of the page „Loaner-Matrix" (REQ-HANGAR-040).
 *
 * @param revisionCount how many revisions are kept, for the tab „Revisionen"
 * @param textCount how many distinct texts the kept revisions hold, for the tab „Texte"
 * @param grantingTypes the granting types by name
 */
@DtoMirror
public record LoanerPairsDto(
    long revisionCount, long textCount, List<LoanerGrantingTypeDto> grantingTypes) {

  /** The tab shown when the backend is unreachable: no granting type. */
  public static final LoanerPairsDto EMPTY = new LoanerPairsDto(0, 0, List.of());
}
