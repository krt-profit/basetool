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
import org.jetbrains.annotations.Nullable;

/**
 * A ship type's concept-ship override as `/ship-data` edits it (REQ-P4K-081).
 *
 * @param state the override
 * @param version the override's own optimistic counter, echoed by a change
 * @param contradictsSources whether the override forces a verdict the sources do not give
 * @param matrixGrantsLoaners whether the applied loaner matrix revision lists the type as granting
 *     loaners, the matrix's share of the sources (REQ-HANGAR-032)
 * @param pledgeListed whether p4kx's pledge dataset lists the type, the dataset's share of the
 *     sources (REQ-P4K-085)
 * @param pledgeStage RSI's production stage the dataset names, or {@code null}
 */
@DtoMirror
public record ConceptOverrideDto(
    ConceptOverride state,
    long version,
    boolean contradictsSources,
    boolean matrixGrantsLoaners,
    boolean pledgeListed,
    @Nullable RsiProductionStatus pledgeStage) {

  /** The override of a type no administrator set. */
  public static final ConceptOverrideDto AUTOMATIC =
      new ConceptOverrideDto(ConceptOverride.AUTOMATIC, 0L, false, false, false, null);
}
