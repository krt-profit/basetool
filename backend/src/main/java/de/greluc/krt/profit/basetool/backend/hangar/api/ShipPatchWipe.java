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

import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Removes the ships a game patch wiped (REQ-PATCH-015): every member's ships bought in-game,
 * created before the patch's live time. A ship of unknown origin, a pledged one and one whose
 * origin is locked stay; a ship without a creation time counts as created before the live time.
 */
public interface ShipPatchWipe {

  /**
   * Counts the ships {@link #wipe} would remove now, without writing.
   *
   * @param liveAt the patch's live time
   * @return the ships and their owners
   */
  @NotNull
  ShipWipeCount countWipeable(@NotNull Instant liveAt);

  /**
   * Lists every hangar entry {@link #wipe} would end now, without writing: the ships it removes and
   * the loaners only they grant.
   *
   * @param liveAt the patch's live time
   * @return the ids of the ships and loaners
   */
  @NotNull
  @Unmodifiable
  Set<UUID> endingWithWipe(@NotNull Instant liveAt);

  /**
   * Lists the members who own a ship {@link #wipe} would remove now, without writing.
   *
   * @param liveAt the patch's live time
   * @return the ids of the owners
   */
  @NotNull
  @Unmodifiable
  Set<UUID> ownersToWipe(@NotNull Instant liveAt);

  /**
   * Takes the loaner locks of every member whose ships or active loadouts a patch change touches,
   * waiting for their running hangar writes (REQ-HANGAR-036). The caller takes them once, before it
   * locks a ship or the mark of an active loadout.
   *
   * @param members the members
   * @throws org.springframework.transaction.IllegalTransactionStateException when no transaction is
   *     active
   * @throws LoanerGrantsBusyException when a catalogue trigger held the loaner-grants lock past its
   *     bound
   */
  void lockMembers(@NotNull Collection<UUID> members);

  /**
   * Takes the loaner locks of the members the patch change turns out to touch, those {@link
   * #lockMembers} took included. It waits for no member's write, since the transaction holds ships
   * by now.
   *
   * @param members the members
   * @throws org.springframework.transaction.IllegalTransactionStateException when no transaction is
   *     active
   * @throws LoanerGrantsBusyException when a catalogue trigger held the loaner-grants lock past its
   *     bound
   * @throws org.springframework.dao.PessimisticLockingFailureException when a hangar write of one
   *     of the members is running; the caller's transaction can only roll back
   */
  void lockFurtherMembers(@NotNull Collection<UUID> members);

  /**
   * Deletes the ships through the ordinary deletion path inside the caller's transaction, so a
   * mission unit that carried one is released with its notice, and brings their owners' loaners in
   * line with the ships they keep (REQ-HANGAR-036); records one summary event in the hangar's trail
   * and refreshes the open hangar pages after the commit.
   *
   * @param liveAt the patch's live time
   * @param patchChangeId the patch change that wiped the ships
   * @param patchLabel its label, the summary event's subject label
   * @return the ships removed and their owners
   * @throws org.springframework.transaction.IllegalTransactionStateException when no transaction is
   *     active
   * @throws LoanerGrantsBusyException when a catalogue trigger held the loaner-grants lock past its
   *     bound
   * @throws org.springframework.dao.PessimisticLockingFailureException when a hangar write of an
   *     owner whose locks the caller did not take is running
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when a ship became
   *     wipeable after its owner's loaners were locked; the caller's transaction can only roll back
   */
  @NotNull
  ShipWipeCount wipe(
      @NotNull Instant liveAt, @NotNull UUID patchChangeId, @NotNull String patchLabel);
}
