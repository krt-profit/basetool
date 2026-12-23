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

package de.greluc.krt.profit.basetool.technical;

import java.math.BigDecimal;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

/**
 * The limits of an inbound decimal number, applied to JSON, bound form values and numbers read from
 * text before anything computes with them (REQ-API-030).
 */
public final class DecimalLimits {

  /** The longest text read as a number, the length Jackson allows a JSON number. */
  public static final int MAX_TEXT_LENGTH = 1_000;

  /**
   * The largest scale in either direction: what the smallest double, {@code 4.9E-324}, needs, so
   * every double lies within it.
   */
  public static final int MAX_SCALE_MAGNITUDE = 325;

  /** Non-instantiable holder of static limits. */
  private DecimalLimits() {}

  /**
   * Reports whether a number's scale lies within the limit; the cost does not depend on the number.
   *
   * @param value the number as read
   * @return {@code true} when its scale is at most {@value #MAX_SCALE_MAGNITUDE} in either
   *     direction
   */
  @Contract(pure = true)
  public static boolean isWithinScale(@NotNull BigDecimal value) {
    return value.scale() >= -MAX_SCALE_MAGNITUDE && value.scale() <= MAX_SCALE_MAGNITUDE;
  }

  /**
   * Reads a number from text within both limits.
   *
   * @param text the number without surrounding blanks
   * @return the number with the scale it was written in
   * @throws NumberFormatException when the text is no number, is longer than {@value
   *     #MAX_TEXT_LENGTH} characters or has a scale beyond the limit
   */
  public static @NotNull BigDecimal parse(@NotNull String text) {
    if (text.length() > MAX_TEXT_LENGTH) {
      throw new NumberFormatException("Number exceeds the maximum length of " + MAX_TEXT_LENGTH);
    }
    BigDecimal value = new BigDecimal(text);
    if (!isWithinScale(value)) {
      throw new NumberFormatException("Number exceeds the maximum scale of " + MAX_SCALE_MAGNITUDE);
    }
    return value;
  }
}
