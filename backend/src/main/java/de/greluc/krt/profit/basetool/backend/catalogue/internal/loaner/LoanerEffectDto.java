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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantOutcome;
import org.jetbrains.annotations.NotNull;

/**
 * What an administrator's write on the page „Loaner-Matrix" did to the members' loaners, which its
 * toast names (REQ-HANGAR-040).
 *
 * @param members how many members' loaners changed
 * @param loanersAdded how many loaners the members newly hold
 * @param loanersRemoved how many loaners the members stopped holding
 * @param detachedUnits how many mission units the removed loaners left, each told of the gap
 */
public record LoanerEffectDto(
    int members, int loanersAdded, int loanersRemoved, int detachedUnits) {

  /**
   * Reads what a trigger did.
   *
   * @param outcome the trigger's outcome
   * @return its page form
   */
  static @NotNull LoanerEffectDto of(@NotNull LoanerGrantOutcome outcome) {
    return new LoanerEffectDto(
        outcome.members(),
        outcome.loanersAdded(),
        outcome.loanersRemoved(),
        outcome.detachedUnits());
  }
}
