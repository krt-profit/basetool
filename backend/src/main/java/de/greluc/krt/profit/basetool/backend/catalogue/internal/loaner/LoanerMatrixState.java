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

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The loaner matrix as one catalogue trigger finds it (REQ-HANGAR-031): the revision in force and
 * the newest kept revision while it was never applied.
 *
 * @param inForce the revision in force, or {@code null} before the first applied one
 * @param pending the newest kept revision while it was never applied, or {@code null}
 */
record LoanerMatrixState(@Nullable InForce inForce, @Nullable Pending pending) {

  /**
   * Reads the revision in force through the current mappings.
   *
   * @return its reading, {@link ResolvedLoanerMatrix#NONE} before the first applied revision
   */
  @NotNull
  ResolvedLoanerMatrix appliedMatrix() {
    return inForce == null ? ResolvedLoanerMatrix.NONE : inForce.matrix();
  }

  /**
   * Tells why the pending revision waits.
   *
   * @return the reason, or {@code null} when none is pending or the pending one may apply
   */
  @Nullable
  LoanerWaitingReason waitingReason() {
    return pending == null ? null : pending.reason();
  }

  /**
   * Builds what the banner „Loaner-Matrix wartet" names.
   *
   * @return the waiting revision with its reason, or {@code null} when none waits
   */
  @Nullable
  LoanerMatrixWaitingDto waiting() {
    if (pending == null) {
      return null;
    }
    LoanerWaitingReason reason = pending.reason();
    if (reason == null) {
      return null;
    }
    return new LoanerMatrixWaitingDto(
        LoanerMatrixRevisionDto.of(pending.revision()),
        reason,
        pending.matrix().openTexts(),
        inForce == null ? null : LoanerMatrixRevisionDto.of(inForce.revision()));
  }

  /**
   * The revision in force.
   *
   * @param application its newest application
   * @param revision the kept revision the application names
   * @param matrix its reading through the current mappings
   */
  record InForce(
      @NotNull LoanerMatrixApplication application,
      @NotNull LoanerMatrixRevision revision,
      @NotNull ResolvedLoanerMatrix matrix) {}

  /**
   * The newest kept revision, never applied.
   *
   * @param revision the newest kept revision, never applied
   * @param matrix its reading through the current mappings
   * @param diff the rows it adds and drops against the revision in force
   * @param reason why it waits, or {@code null} when every text is resolved within the threshold
   */
  record Pending(
      @NotNull LoanerMatrixRevision revision,
      @NotNull ResolvedLoanerMatrix matrix,
      @NotNull LoanerRowDiff diff,
      @Nullable LoanerWaitingReason reason) {}
}
