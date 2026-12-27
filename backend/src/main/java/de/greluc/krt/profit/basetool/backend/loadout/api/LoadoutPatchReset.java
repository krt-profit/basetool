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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** The active loadout marks a patch change clears (REQ-LOADOUT-023). */
public interface LoadoutPatchReset {

  /**
   * Counts what {@link #reset} would clear now, without writing.
   *
   * @param liveAt the patch's live time
   * @param endingShips the ships and loaners the same patch change ends before the reset, whose
   *     marks go with them and are not counted
   * @return the ships whose mark was set before the live time, and their owners
   */
  @NotNull
  LoadoutResetCount countResettable(@NotNull Instant liveAt, @NotNull Set<UUID> endingShips);

  /**
   * Lists the members whose marks {@link #reset} would clear now, without writing.
   *
   * @param liveAt the patch's live time
   * @return the ids of the members
   */
  @NotNull
  @Unmodifiable
  Set<UUID> membersToReset(@NotNull Instant liveAt);

  /**
   * Clears every active mark set before the live time inside the caller's transaction; the loadouts
   * stay. Records one summary event in the loadout audit trail and tells each affected member once.
   *
   * <p>The caller holds the loaner locks of {@link #membersToReset}: a hangar write of one of them
   * can take several marks in another order than the reset.
   *
   * @param liveAt the patch's live time
   * @param patchChangeId the patch change that cleared the marks
   * @param patchLabel its label, the summary event's subject label
   * @return the ships whose mark was cleared, and their owners
   * @throws org.springframework.transaction.IllegalTransactionStateException when no transaction is
   *     active
   */
  @NotNull
  LoadoutResetCount reset(
      @NotNull Instant liveAt, @NotNull UUID patchChangeId, @NotNull String patchLabel);
}
