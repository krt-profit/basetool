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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the waiting revision the banner „Loaner-Matrix wartet" names (REQ-HANGAR-033).
 *
 * @param revision the waiting revision
 * @param reason why it waits
 * @param openTexts how many of its texts are open
 * @param inForce the revision that holds until then, or {@code null}
 */
@DtoMirror
public record LoanerMatrixWaitingDto(
    LoanerMatrixRevisionDto revision,
    LoanerWaitingReason reason,
    int openTexts,
    @Nullable LoanerMatrixRevisionDto inForce) {

  /**
   * Whether the revision waits for an administrator past the half-rows threshold.
   *
   * @return {@code true} for {@link LoanerWaitingReason#ROW_THRESHOLD}
   */
  public boolean pastThreshold() {
    return reason == LoanerWaitingReason.ROW_THRESHOLD;
  }
}
