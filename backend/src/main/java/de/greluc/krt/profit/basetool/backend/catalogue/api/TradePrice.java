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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a terminal pays or asks for one SCU of a commodity it trades.
 *
 * @param expected the price a trade is expected to run at (REQ-DATA-030)
 * @param last the price last reported
 */
public record TradePrice(@NotNull BigDecimal expected, @NotNull BigDecimal last) {

  /**
   * Reads one side of a price row.
   *
   * @param last the side's last reported price
   * @param average UEX's running average of that price, or {@code null} without one
   * @return the price, or {@code null} when the terminal does not trade the side
   */
  @Nullable
  public static TradePrice of(@Nullable BigDecimal last, @Nullable BigDecimal average) {
    BigDecimal expected = ExpectedPrice.of(last, average);
    return expected == null || last == null ? null : new TradePrice(expected, last);
  }
}
