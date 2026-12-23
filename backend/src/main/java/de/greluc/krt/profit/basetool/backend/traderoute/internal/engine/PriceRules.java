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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import de.greluc.krt.profit.basetool.backend.traderoute.api.PriceAge;
import java.time.Duration;
import java.time.Instant;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Judges a price row by UEX's report time and its inventory grade, 1 for empty to 7 for full, 0 for
 * a side that is not traded (REQ-TRADE-004, REQ-TRADE-005).
 *
 * @param fresh up to which age a price is fresh
 * @param expire up to which age a price is used at all
 * @param minBuyGrade from which grade on stock is probably there
 * @param maxSellGrade up to which grade demand is probably there
 */
public record PriceRules(
    @NotNull Duration fresh, @NotNull Duration expire, int minBuyGrade, int maxSellGrade) {

  /** The inventory grade of a side the terminal does not trade (REQ-TRADE-003). */
  public static final int NOT_TRADED = 0;

  /**
   * Puts a price into its age band.
   *
   * @param reportedAt when UEX's data of the row was reported, or {@code null} when unknown
   * @param now the time to judge by
   * @return the band; an unknown report time is expired
   */
  @NotNull
  public PriceAge age(@Nullable Instant reportedAt, @NotNull Instant now) {
    if (reportedAt == null || reportedAt.isBefore(now.minus(expire))) {
      return PriceAge.EXPIRED;
    }
    return reportedAt.isBefore(now.minus(fresh)) ? PriceAge.STALE : PriceAge.FRESH;
  }

  /**
   * Tells until when a price stays in its band.
   *
   * @param reportedAt when UEX's data of the row was reported
   * @param age the band it is in, never {@link PriceAge#EXPIRED}
   * @return the last instant of the band
   */
  @NotNull
  public Instant until(@NotNull Instant reportedAt, @NotNull PriceAge age) {
    return switch (age) {
      case FRESH -> reportedAt.plus(fresh);
      case STALE -> reportedAt.plus(expire);
      case EXPIRED -> throw new IllegalArgumentException("An expired price stays expired");
    };
  }

  /**
   * Whether the stock a price is for is probably there.
   *
   * @param age the price's band
   * @param grade the terminal's stock grade, or {@code null} when unknown
   * @return {@code true} for a fresh price whose grade leaves room
   */
  public boolean isPurchaseLikely(@NotNull PriceAge age, @Nullable Integer grade) {
    return age == PriceAge.FRESH && grade != null && grade >= minBuyGrade;
  }

  /**
   * Whether the demand a price is for is probably there.
   *
   * @param age the price's band
   * @param grade the terminal's stock grade, or {@code null} when unknown
   * @return {@code true} for a fresh price whose grade leaves room
   */
  public boolean isSaleLikely(@NotNull PriceAge age, @Nullable Integer grade) {
    return age == PriceAge.FRESH && grade != null && grade > NOT_TRADED && grade <= maxSellGrade;
  }
}
