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

import java.time.Instant;
import org.jetbrains.annotations.NotNull;

/**
 * When and how a kept revision was last applied (REQ-HANGAR-031).
 *
 * @param appliedAt when it was applied
 * @param mode how it came into force
 */
public record LoanerApplicationDto(@NotNull Instant appliedAt, @NotNull LoanerApplyMode mode) {

  /**
   * Reads an application.
   *
   * @param application the stored application
   * @return its page form
   */
  static @NotNull LoanerApplicationDto of(@NotNull LoanerMatrixApplication application) {
    return new LoanerApplicationDto(application.getAppliedAt(), application.getMode());
  }
}
