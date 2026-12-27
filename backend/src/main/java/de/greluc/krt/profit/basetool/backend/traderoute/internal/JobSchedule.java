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

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import org.jetbrains.annotations.NotNull;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;

/**
 * When one of the route tool's own data jobs runs.
 *
 * @param cron the cron expression in UTC, or {@link Scheduled#CRON_DISABLED} for a job that is
 *     switched off
 */
public record JobSchedule(@NotNull String cron) {

  /**
   * Tells whether the job runs at all.
   *
   * @return {@code false} for a job that is switched off
   */
  public boolean isOn() {
    return !Scheduled.CRON_DISABLED.equals(cron);
  }

  /**
   * Measures the pause between the next two runs.
   *
   * @param now the current time
   * @return the pause, or zero when no two runs follow
   */
  @NotNull
  public Duration interval(@NotNull Instant now) {
    if (!isOn()) {
      return Duration.ZERO;
    }
    CronExpression runs = CronExpression.parse(cron);
    ZonedDateTime first = runs.next(now.atZone(ZoneOffset.UTC));
    ZonedDateTime second = first == null ? null : runs.next(first);
    return second == null ? Duration.ZERO : Duration.between(first, second);
  }
}
