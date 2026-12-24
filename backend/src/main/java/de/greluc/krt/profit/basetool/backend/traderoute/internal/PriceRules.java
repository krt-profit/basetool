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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a price row is judged by: UEX's report time and the inventory grade, 1 for empty to 7 for
 * full, 0 for a side that is not traded (REQ-TRADE-004, REQ-TRADE-005).
 *
 * @param limits the age limits
 * @param minBuyGrade from which grade on stock is probably there
 * @param maxSellGrade up to which grade demand is probably there
 */
public record PriceRules(@NotNull TradePriceLimits limits, int minBuyGrade, int maxSellGrade) {

  /** The inventory grade of a side the terminal does not trade (REQ-TRADE-003). */
  public static final int NOT_TRADED = 0;

  /**
   * Whether the stock a price is for is probably there.
   *
   * @param age the price's band
   * @param grade the terminal's stock grade, or {@code null} when unknown
   * @return {@code true} for a fresh price whose grade leaves room
   */
  public boolean isPurchaseLikely(@NotNull TradePriceAge age, @Nullable Integer grade) {
    return age == TradePriceAge.FRESH && grade != null && grade >= minBuyGrade;
  }

  /**
   * Whether the demand a price is for is probably there.
   *
   * @param age the price's band
   * @param grade the terminal's stock grade, or {@code null} when unknown
   * @return {@code true} for a fresh price whose grade leaves room
   */
  public boolean isSaleLikely(@NotNull TradePriceAge age, @Nullable Integer grade) {
    return age == TradePriceAge.FRESH
        && grade != null
        && grade > NOT_TRADED
        && grade <= maxSellGrade;
  }
}
