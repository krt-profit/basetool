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

package de.greluc.krt.profit.basetool.backend.kernel;

import org.hibernate.exception.ConstraintViolationException;
import org.jetbrains.annotations.NotNull;
import org.springframework.dao.DataIntegrityViolationException;

/** Tells which database constraint refused a write. */
public final class ConstraintViolations {

  private ConstraintViolations() {}

  /**
   * Whether a write failed on one named constraint.
   *
   * @param failure the failed write
   * @param constraint the constraint's name in the database
   * @return whether that constraint refused the write
   */
  public static boolean isOf(
      @NotNull DataIntegrityViolationException failure, @NotNull String constraint) {
    return failure.getCause() instanceof ConstraintViolationException violation
        && constraint.equals(violation.getConstraintName());
  }
}
