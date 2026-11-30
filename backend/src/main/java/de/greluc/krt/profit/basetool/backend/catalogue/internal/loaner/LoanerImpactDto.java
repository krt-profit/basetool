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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerImpact;
import java.time.Instant;
import org.jetbrains.annotations.NotNull;

/**
 * The line „Wirkung" of the waiting revision's frame (REQ-HANGAR-037): what applying the revision
 * would do to the members' loaners now, computed when the tab opens and labelled with that time.
 *
 * @param members how many members' loaners would change
 * @param loanersAdded how many loaners the members would newly hold
 * @param loanersRemoved how many loaners the members would stop holding
 * @param removedAssigned how many of the removed loaners a mission unit carries
 * @param computedAt when the dry run was computed
 */
public record LoanerImpactDto(
    int members,
    int loanersAdded,
    int loanersRemoved,
    int removedAssigned,
    @NotNull Instant computedAt) {

  /**
   * Labels a dry run with its time.
   *
   * @param impact the dry run
   * @param computedAt when it was computed
   * @return the line's content
   */
  static @NotNull LoanerImpactDto of(@NotNull LoanerImpact impact, @NotNull Instant computedAt) {
    return new LoanerImpactDto(
        impact.members(),
        impact.loanersAdded(),
        impact.loanersRemoved(),
        impact.removedAssigned(),
        computedAt);
  }
}
