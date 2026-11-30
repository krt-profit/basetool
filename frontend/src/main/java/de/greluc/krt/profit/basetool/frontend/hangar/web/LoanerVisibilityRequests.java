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

package de.greluc.krt.profit.basetool.frontend.hangar.web;

import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerBulkVisibilityRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerBulkVisibilityResultDto;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The checks a bulk hide or show passes in the frontend before it is forwarded, and the answer when
 * the backend sends none, shared by „Meine Schiffe" and the admin member hangar (REQ-HANGAR-044).
 */
final class LoanerVisibilityRequests {

  private LoanerVisibilityRequests() {}

  /**
   * Tells whether a bulk request selects nothing or lacks the flag.
   *
   * @param request the posted request, or {@code null}
   * @return {@code true} to refuse it
   */
  @Contract("null -> true")
  static boolean isIncomplete(@Nullable LoanerBulkVisibilityRequestDto request) {
    return request == null
        || request.hidden() == null
        || request.shipIds() == null
        || request.shipIds().isEmpty();
  }

  /**
   * Returns the backend's counts, or no change when it sent no body.
   *
   * @param result the backend's answer, or {@code null}
   * @return the counts to answer with
   */
  static @NotNull LoanerBulkVisibilityResultDto orNone(
      @Nullable LoanerBulkVisibilityResultDto result) {
    return result != null ? result : new LoanerBulkVisibilityResultDto(0, 0);
  }
}
