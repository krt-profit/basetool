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
 * The waiting revision's frame on the tab „Revisionen" (REQ-HANGAR-033): the banner's facts, the
 * diff box „Neu" / „Entfällt" against the revision in force with the pair overrides each row
 * affects, and the line „Wirkung", the dry run of applying it now (REQ-HANGAR-037).
 *
 * @param waiting the waiting revision and why it waits
 * @param added the rows it adds, as the article writes them, each with the *Grant* overrides it
 *     covers
 * @param dropped the rows of the revision in force it drops, each with the *Do not grant* overrides
 *     it takes with it
 * @param impact what applying it would do to the members' loaners now
 */
public record LoanerMatrixPendingDto(
    @NotNull LoanerMatrixWaitingDto waiting,
    @NotNull @Unmodifiable List<LoanerDiffRowDto> added,
    @NotNull @Unmodifiable List<LoanerDiffRowDto> dropped,
    @NotNull LoanerImpactDto impact) {

  /**
   * Copies the rows so the frame stays immutable.
   *
   * @param waiting the waiting revision and why it waits
   * @param added the rows it adds
   * @param dropped the rows it drops
   * @param impact what applying it would do to the members' loaners now
   */
  public LoanerMatrixPendingDto {
    added = List.copyOf(added);
    dropped = List.copyOf(dropped);
  }
}
