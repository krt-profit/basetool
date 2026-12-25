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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Validated configuration of the loadouts (prefix {@code app.loadouts}). A violation refuses to
 * start the context.
 *
 * @param reportsPerHour how many reports a member may make within an hour, of all kinds together,
 *     default 10 (REQ-LOADOUT-049)
 * @param reportRetention how long closed reports are kept; see {@link ReportRetention}
 */
@Validated
@ConfigurationProperties("app.loadouts")
public record LoadoutProperties(
    @DefaultValue("10") @Min(1) @Max(1000) int reportsPerHour,
    @DefaultValue @Valid @NotNull ReportRetention reportRetention) {

  /**
   * The daily cleanup of closed reports.
   *
   * @param enabled whether the cleanup runs (default {@code true}, {@code false} under the {@code
   *     test} profile)
   * @param maxAge how long a closed report is kept; at least one day, default {@code P90D}
   * @param interval the pause between two runs; at least one minute, default {@code PT24H}
   */
  public record ReportRetention(
      @DefaultValue("true") boolean enabled,
      @DefaultValue("P90D") @NotNull @DurationMin(days = 1) Duration maxAge,
      @DefaultValue("PT24H") @NotNull @DurationMin(minutes = 1) Duration interval) {}
}
