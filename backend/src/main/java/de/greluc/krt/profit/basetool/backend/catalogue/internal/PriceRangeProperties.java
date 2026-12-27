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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the price range job, bound from {@code traderoute.price-ranges.*} and checked at
 * startup (REQ-TRADE-198).
 *
 * @param interval the time from one complete run to the next, at least one hour
 * @param spread the largest random shift of the next run, either way, shorter than half the
 *     interval
 */
@Validated
@ConfigurationProperties(prefix = "traderoute.price-ranges")
public record PriceRangeProperties(
    @DefaultValue("PT6H") @NotNull @DurationMin(hours = 1) Duration interval,
    @DefaultValue("PT1H") @NotNull @DurationMin(seconds = 0) Duration spread) {

  /**
   * Whether the spread keeps the next run after the one it is placed from.
   *
   * @return {@code true} when twice the spread is shorter than the interval
   */
  @AssertTrue(message = "traderoute.price-ranges.spread must be shorter than half the interval")
  public boolean isSpreadWithinInterval() {
    return AttemptSchedule.spreadFits(interval, spread);
  }
}
