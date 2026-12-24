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

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import java.time.Duration;
import java.time.Instant;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The age limits of a commodity price in days (REQ-TRADE-004), bound from {@code
 * traderoute.prices.*} and checked at startup. Starmap and trade routes judge by the same limits.
 *
 * @param freshDays up to which age a price is fresh
 * @param expireDays up to which age a price counts
 */
@Validated
@ConfigurationProperties(prefix = "traderoute.prices")
public record TradePriceLimits(
    @DefaultValue("7") @Min(1) int freshDays, @DefaultValue("15") @Min(1) int expireDays) {

  /**
   * Whether a price turns stale before it expires; startup fails when it does not.
   *
   * @return {@code true} when the fresh limit does not exceed the expiry
   */
  @AssertTrue(
      message = "traderoute.prices.fresh-days must not exceed traderoute.prices.expire-days")
  public boolean isFreshBeforeExpiry() {
    return freshDays <= expireDays;
  }

  /**
   * Puts a price into its age band.
   *
   * @param reportedAt when UEX's data was reported, or {@code null} when unknown
   * @param now the time to judge by
   * @return the band; an unknown report time is expired
   */
  @NotNull
  public TradePriceAge ageOf(@Nullable Instant reportedAt, @NotNull Instant now) {
    if (reportedAt == null || reportedAt.isBefore(now.minus(Duration.ofDays(expireDays)))) {
      return TradePriceAge.EXPIRED;
    }
    return reportedAt.isBefore(now.minus(Duration.ofDays(freshDays)))
        ? TradePriceAge.STALE
        : TradePriceAge.FRESH;
  }

  /**
   * Tells until when a price stays in its band.
   *
   * @param reportedAt when UEX's data was reported
   * @param age the band it is in, never {@link TradePriceAge#EXPIRED}
   * @return the last instant of the band
   */
  @NotNull
  public Instant until(@NotNull Instant reportedAt, @NotNull TradePriceAge age) {
    return switch (age) {
      case FRESH -> reportedAt.plus(Duration.ofDays(freshDays));
      case STALE -> reportedAt.plus(Duration.ofDays(expireDays));
      case EXPIRED -> throw new IllegalArgumentException("An expired price stays expired");
    };
  }
}
