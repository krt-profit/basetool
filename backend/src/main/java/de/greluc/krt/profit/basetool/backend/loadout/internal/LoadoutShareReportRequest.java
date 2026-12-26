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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Write DTO that reports a shared loadout (REQ-LOADOUT-041). The text is stripped; a blank one
 * counts as none.
 *
 * @param code the code as typed; the lookup judges its text
 * @param text what is wrong, at most 500 characters, or {@code null}
 */
public record LoadoutShareReportRequest(@Nullable String code, @Nullable String text) {

  /** The longest text. */
  public static final int MAX_TEXT = 500;

  /** Strips and composes the text. */
  public LoadoutShareReportRequest {
    text = StringNormalization.blankToNull(StringNormalization.stripAndCompose(text));
  }

  /**
   * Names neither the code nor the text (REQ-TRADE-089).
   *
   * @return the masked text
   */
  @Override
  public @NotNull String toString() {
    return "LoadoutShareReportRequest[]";
  }
}
