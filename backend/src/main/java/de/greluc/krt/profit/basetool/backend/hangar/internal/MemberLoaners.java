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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * The member side of the loaners for a hangar write that can change them (REQ-HANGAR-036): the
 * write takes the loaner locks of the member at its start, before it reads a ship type or locks a
 * ship, and brings the member's loaners in line once its own writes are done, in its transaction.
 */
@Component
@RequiredArgsConstructor
class MemberLoaners {

  private final LoanerLocks locks;
  private final LoanerHoldings holdings;

  /**
   * Takes the shared loaner-grants lock, waiting a bounded time for a catalogue trigger, and the
   * member's loaner lock, waiting for the member's other writes.
   *
   * @param member the member whose ships the write changes
   * @throws de.greluc.krt.profit.basetool.backend.hangar.api.LoanerGrantsBusyException when a
   *     catalogue trigger held the grants lock past the bound
   */
  void lock(@NotNull UUID member) {
    locks.forMembers(List.of(member));
  }

  /**
   * Takes the shared loaner-grants lock and the member's loaner lock, waiting for a catalogue
   * trigger as long as it runs; for the daily repair run, which no one waits for.
   *
   * @param member the member whose loaners the run repairs
   */
  void lockWaiting(@NotNull UUID member) {
    locks.forMembersWaiting(List.of(member));
  }

  /**
   * Lists the loaners {@link #settle} would end once one of the member's ships is gone, so a
   * deletion locks them together with the ship; the caller took {@link #lock(UUID)}.
   *
   * @param member the member whose ship goes
   * @param leaving the ship that goes
   * @return the ids of the loaner rows
   */
  @NotNull
  @Unmodifiable
  Set<UUID> endingWithout(@NotNull UUID member, @NotNull UUID leaving) {
    return holdings.endingWithout(List.of(member), Set.of(leaving));
  }

  /**
   * Brings the member's loaners in line with their ships; the caller took {@link #lock(UUID)}.
   *
   * @param member the member whose ships the write changed
   * @param trigger the write
   * @return what changed
   */
  @NotNull
  LoanerReconcile settle(@NotNull UUID member, @NotNull LoanerTrigger trigger) {
    return holdings.reconcile(List.of(member), trigger);
  }
}
