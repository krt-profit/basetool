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

package de.greluc.krt.profit.basetool.backend.hangar.api;

/**
 * What bringing a member's loaners in line after a batch of ship writes changed (REQ-HANGAR-036).
 *
 * @param added how many loaners the member newly holds
 * @param removed how many loaners the member no longer holds
 * @param detachedUnits how many mission units the removed loaners left
 */
public record LoanerSettlement(int added, int removed, int detachedUnits) {

  /** The settlement of a batch that changed none of the member's loaners. */
  public static final LoanerSettlement NONE = new LoanerSettlement(0, 0, 0);
}
