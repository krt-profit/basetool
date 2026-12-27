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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportFailure;
import java.io.Serial;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A P4K import job that ends for a known reason, before it wrote anything (REQ-P4K-122). */
@Getter
final class P4kImportRefusedException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  /** Why the job ends, as the job stores it. */
  private final P4kImportFailure reason;

  /**
   * Creates the exception.
   *
   * @param reason why the job ends
   * @param message the reason with its details, for the log
   */
  P4kImportRefusedException(@NotNull P4kImportFailure reason, @NotNull String message) {
    this(reason, message, null);
  }

  /**
   * Creates the exception with the failure behind it.
   *
   * @param reason why the job ends
   * @param message the reason with its details, for the log
   * @param cause the failure, or {@code null}
   */
  P4kImportRefusedException(
      @NotNull P4kImportFailure reason, @NotNull String message, @Nullable Throwable cause) {
    super(message, cause);
    this.reason = reason;
  }
}
