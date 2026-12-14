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

package de.greluc.krt.profit.basetool.backend.reputation.api;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Clears the faction standings a game patch reset (REQ-PATCH-019): every standing of every member
 * last stored before the patch's live time. A standing stored after it is a post-patch fact and
 * stays.
 */
public interface ReputationPatchReset {

  /**
   * Counts what {@link #reset} would clear now, without writing.
   *
   * @param liveAt the patch's live time
   * @return the standings stored before it and the members who hold them
   */
  @NotNull
  ReputationResetCount countResettable(@NotNull Instant liveAt);

  /**
   * Deletes every standing stored before the live time inside the caller's transaction. Records one
   * summary event in the reputation audit trail and refreshes the affected members' and the unit
   * reputation pages after the commit.
   *
   * @param liveAt the patch's live time
   * @param patchChangeId the patch change that reset the standings
   * @param patchLabel its label, the summary event's subject label
   * @return the standings cleared and the members who held them
   * @throws org.springframework.transaction.IllegalTransactionStateException when no transaction is
   *     active
   */
  @NotNull
  ReputationResetCount reset(
      @NotNull Instant liveAt, @NotNull UUID patchChangeId, @NotNull String patchLabel);
}
