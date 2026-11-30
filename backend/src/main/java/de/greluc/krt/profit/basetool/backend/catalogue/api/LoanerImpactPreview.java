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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import org.jetbrains.annotations.NotNull;

/**
 * Computes what a candidate reading of the loaner matrix would do to the members' loaners, for the
 * dry run „Wirkung" of a pending revision (REQ-HANGAR-037). Implemented by the hangar with the same
 * computation its reconciler applies; it reads and never writes. Joins the caller's transaction.
 */
public interface LoanerImpactPreview {

  /**
   * Compares the loaners the given grants would give every member with the loaners they hold.
   *
   * @param candidate the pairs the candidate reading grants, by the granting ship types asked about
   * @return the members touched, the loaners added and removed, and how many removed ones a mission
   *     unit carries
   */
  @NotNull
  LoanerImpact preview(@NotNull LoanerGrants candidate);
}
