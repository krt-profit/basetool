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
 * Frontend mirror of one granting type of the tab „Paare" with its pairs (REQ-HANGAR-040).
 *
 * @param shipType the granting type
 * @param effectiveLoaners how many of its pairs grant now
 * @param flagged whether a pair of it is flagged
 * @param pairs its pairs by the loaner's name
 */
@DtoMirror
public record LoanerGrantingTypeDto(
    LoanerTypeDto shipType, int effectiveLoaners, boolean flagged, List<LoanerPairDto> pairs) {}
