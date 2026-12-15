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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import org.jetbrains.annotations.NotNull;

/** The rule a curator's reason follows (REQ-P4K-093, REQ-P4K-099): one sentence on one line. */
public final class P4kCorrectionReasons {

  /** Non-instantiable. */
  private P4kCorrectionReasons() {}

  /**
   * Trims a reason and refuses one that is blank or spans lines.
   *
   * @param reason the reason
   * @return the trimmed reason
   * @throws BadRequestException when the reason is blank or spans lines
   */
  @NotNull
  public static String oneLine(@NotNull String reason) {
    String trimmed = reason.strip();
    if (trimmed.isEmpty() || trimmed.lines().count() > 1) {
      throw new BadRequestException("A reason is one sentence on one line.");
    }
    return trimmed;
  }
}
