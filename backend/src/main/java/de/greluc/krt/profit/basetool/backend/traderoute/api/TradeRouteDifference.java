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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A value of a stored route beside today's (REQ-TRADE-085).
 *
 * @param before the stored value, or {@code null} when it was unknown
 * @param now today's value, or {@code null} when it is unknown
 * @param difference today's value less the stored one, or {@code null} without both
 * @param percent the difference in percent of the stored value, or {@code null} without both or
 *     when the stored value is zero
 */
public record TradeRouteDifference(
    @Nullable BigDecimal before,
    @Nullable BigDecimal now,
    @Nullable BigDecimal difference,
    @Nullable BigDecimal percent) {

  private static final int PERCENT_DECIMALS = 1;
  private static final int HUNDRED_EXPONENT = 2;

  /**
   * Compares two values.
   *
   * @param before the stored value, or {@code null} when it was unknown
   * @param now today's value, or {@code null} when it is unknown
   * @return both with their difference
   */
  @NotNull
  public static TradeRouteDifference of(@Nullable BigDecimal before, @Nullable BigDecimal now) {
    if (before == null || now == null) {
      return new TradeRouteDifference(before, now, null, null);
    }
    BigDecimal difference = now.subtract(before);
    BigDecimal percent =
        before.signum() == 0
            ? null
            : difference
                .movePointRight(HUNDRED_EXPONENT)
                .divide(before.abs(), PERCENT_DECIMALS, RoundingMode.HALF_UP);
    return new TradeRouteDifference(before, now, difference, percent);
  }

  /**
   * Whether the value changed by at least a share of the stored one.
   *
   * @param percent the share in percent
   * @return {@code true} from exactly that share on, before any rounding
   */
  public boolean isAtLeast(int percent) {
    return before != null
        && difference != null
        && before.signum() != 0
        && difference
                .abs()
                .movePointRight(HUNDRED_EXPONENT)
                .compareTo(before.abs().multiply(BigDecimal.valueOf(percent)))
            >= 0;
  }
}
