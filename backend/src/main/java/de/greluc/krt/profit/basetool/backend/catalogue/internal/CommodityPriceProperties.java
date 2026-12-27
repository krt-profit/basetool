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

import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the commodity price job, bound from {@code traderoute.prices.*} and checked at
 * startup (REQ-TRADE-002).
 *
 * @param interval the pause between two runs
 * @param initialDelay the wait after the start before the first run, which lets the UEX sweep take
 *     the sync lock first
 */
@Validated
@ConfigurationProperties(prefix = "traderoute.prices")
public record CommodityPriceProperties(
    @DefaultValue(DEFAULT_INTERVAL) @NotNull @DurationMin(minutes = MIN_INTERVAL_MINUTES)
        Duration interval,
    @DefaultValue(DEFAULT_INITIAL_DELAY) @NotNull @DurationMin(seconds = 0) Duration initialDelay) {

  /** The default pause between two runs. */
  static final String DEFAULT_INTERVAL = "PT1H";

  /** The default wait before the first run. */
  static final String DEFAULT_INITIAL_DELAY = "PT1M";

  private static final long MIN_INTERVAL_MINUTES = 5;
}
