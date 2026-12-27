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

import java.math.BigDecimal;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.Nullable;

/**
 * The price a trade at a terminal is expected to run at (REQ-DATA-030): UEX's running average of
 * the side, or its last reported price where UEX has no average. A single report strays further
 * from the next one than the average does.
 */
public final class ExpectedPrice {

  /** Non-instantiable static-helper holder. */
  private ExpectedPrice() {}

  /**
   * The expected price of one side of a terminal's price row.
   *
   * @param lastReported the side's last reported price; absent, zero or negative means the terminal
   *     does not trade the side
   * @param average UEX's running average of that price; absent, zero or negative means UEX has none
   * @return the average, else the last reported price; {@code null} when the side is not traded,
   *     whatever average is stored
   */
  @Nullable
  @Contract(value = "null, _ -> null", pure = true)
  public static BigDecimal of(@Nullable BigDecimal lastReported, @Nullable BigDecimal average) {
    if (!isPositive(lastReported)) {
      return null;
    }
    return isPositive(average) ? average : lastReported;
  }

  /**
   * Whether UEX reported an amount.
   *
   * @param price the price, or {@code null}
   * @return {@code true} above zero
   */
  @Contract(value = "null -> false", pure = true)
  private static boolean isPositive(@Nullable BigDecimal price) {
    return price != null && price.signum() > 0;
  }
}
