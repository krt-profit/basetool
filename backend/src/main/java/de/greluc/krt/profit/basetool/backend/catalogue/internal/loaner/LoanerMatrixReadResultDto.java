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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The outcome of one read of the RSI loaner article, scheduled or "read now" (REQ-HANGAR-025).
 *
 * @param outcome what the read came to
 * @param revisionId the revision the read kept or confirmed, or {@code null} when it kept none
 * @param stamp that revision's "Last Updated" line, or {@code null}
 * @param rows that revision's row count, {@code 0} without a revision
 */
public record LoanerMatrixReadResultDto(
    @NotNull LoanerMatrixReadOutcome outcome,
    @Nullable UUID revisionId,
    @Nullable String stamp,
    int rows) {

  /**
   * The result of a read that kept or confirmed no revision.
   *
   * @param outcome {@link LoanerMatrixReadOutcome#RESHAPED} or {@link
   *     LoanerMatrixReadOutcome#FAILED}
   * @return the result without a revision
   */
  public static @NotNull LoanerMatrixReadResultDto without(
      @NotNull LoanerMatrixReadOutcome outcome) {
    return new LoanerMatrixReadResultDto(outcome, null, null, 0);
  }
}
