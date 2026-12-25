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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.datajob.DataJobRuns;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Runs the cleanup of the reports on its schedule, whatever the switch of the route tool. */
@Component
@RequiredArgsConstructor
class StopRatingCleanupTask {

  private final StopRatingCleanup cleanup;
  private final DataJobRuns runs;
  private final TaskMetrics taskMetrics;
  private final TradeRouteProperties properties;

  /** Runs the cleanup; {@link TaskMetrics} records and swallows a failure. */
  @Scheduled(
      cron = "${traderoute.ratings.cleanup-cron:" + TradeRouteProperties.Ratings.CLEANUP_CRON + "}",
      zone = "UTC")
  void deleteEndedReports() {
    taskMetrics.recordCounting(
        ScheduledJob.STOP_RATING_CLEANUP,
        () -> runs.recorded(ScheduledJob.STOP_RATING_CLEANUP, cleanup::run));
  }

  /**
   * Publishes that the job is scheduled, so its staleness alert applies from the start; a job that
   * is switched off publishes nothing and raises none.
   */
  @PostConstruct
  void publishEnabledGauge() {
    if (properties.ratings().cleanupSchedule().isOn()) {
      taskMetrics.markEnabled(ScheduledJob.STOP_RATING_CLEANUP);
    }
  }
}
