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

/**
 * What a candidate reading of the loaner matrix would do to the members' loaners now, as the dry
 * run of a pending revision computes it (REQ-HANGAR-037); nothing is stored or written.
 *
 * @param members how many members' loaners would change
 * @param loanersAdded how many loaners the members would newly hold
 * @param loanersRemoved how many loaners the members would stop holding
 * @param removedAssigned how many of the removed loaners a mission unit carries
 */
public record LoanerImpact(int members, int loanersAdded, int loanersRemoved, int removedAssigned) {

  /** The impact of a reading that changes no member's loaners. */
  public static final LoanerImpact NONE = new LoanerImpact(0, 0, 0, 0);
}
