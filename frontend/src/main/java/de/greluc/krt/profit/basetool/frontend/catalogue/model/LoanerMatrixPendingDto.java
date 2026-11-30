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
 * Frontend mirror of the waiting revision's frame on the tab „Revisionen" (REQ-HANGAR-033,
 * REQ-HANGAR-037).
 *
 * @param waiting the waiting revision and why it waits
 * @param added the rows it adds, each with the pair overrides it affects
 * @param dropped the rows of the applied revision it drops, each with the pair overrides it affects
 * @param impact the dry run of applying it now
 */
@DtoMirror
public record LoanerMatrixPendingDto(
    LoanerMatrixWaitingDto waiting,
    List<LoanerDiffRowDto> added,
    List<LoanerDiffRowDto> dropped,
    LoanerImpactDto impact) {}
