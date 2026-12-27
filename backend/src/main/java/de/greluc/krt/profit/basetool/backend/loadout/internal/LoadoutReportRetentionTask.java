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

import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import jakarta.annotation.PostConstruct;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The daily deletion of the reports about loadouts that were closed longer ago than {@code
 * app.loadouts.report-retention.max-age} (REQ-LOADOUT-049).
 */
@Component
@ConditionalOnProperty(
    prefix = "app.loadouts.report-retention",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
@Slf4j
@RequiredArgsConstructor
public class LoadoutReportRetentionTask {

  private final LoadoutReportRetentionService retentionService;
  private final TaskMetrics taskMetrics;
  private final LoadoutProperties properties;
  private final Clock clock;

  /**
   * Deletes the expired reports, publishing the {@code loadout_report_cleanup} job metrics; a
   * failure is recorded and swallowed by {@link TaskMetrics}.
   */
  @Scheduled(fixedDelayString = "${app.loadouts.report-retention.interval:PT24H}")
  public void deleteExpiredReports() {
    taskMetrics.recordCounting(ScheduledJob.LOADOUT_REPORT_CLEANUP, this::deleteExpired);
  }

  /**
   * Runs one deletion.
   *
   * @return the number of reports deleted
   */
  private int deleteExpired() {
    int deleted =
        retentionService.deleteClosedBefore(
            clock.instant().minus(properties.reportRetention().maxAge()));
    log.info("Loadout report retention: {} closed reports deleted.", deleted);
    return deleted;
  }

  /**
   * Publishes {@code basetool_scheduled_job_enabled{task="loadout_report_cleanup"} = 1}, so {@code
   * ScheduledJobStale} can tell a disabled cleanup from one that never succeeded.
   */
  @PostConstruct
  void publishEnabledGauge() {
    taskMetrics.markEnabled(ScheduledJob.LOADOUT_REPORT_CLEANUP);
  }
}
