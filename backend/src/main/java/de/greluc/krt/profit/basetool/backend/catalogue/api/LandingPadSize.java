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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import org.jetbrains.annotations.Nullable;

/** The game's landing pad sizes in ascending order, which also grade a ship and a jump tunnel. */
public enum LandingPadSize {
  /** Extra small. */
  XS,

  /** Small. */
  S,

  /** Medium. */
  M,

  /** Large. */
  L,

  /** Extra large. */
  XL;

  /**
   * Reads a size by its code.
   *
   * @param code the code, e.g. {@code XL}, or {@code null}
   * @return the size, or {@code null} for {@code null} and an unknown code
   */
  @Nullable
  public static LandingPadSize parse(@Nullable String code) {
    for (LandingPadSize size : values()) {
      if (size.name().equals(code)) {
        return size;
      }
    }
    return null;
  }
}
