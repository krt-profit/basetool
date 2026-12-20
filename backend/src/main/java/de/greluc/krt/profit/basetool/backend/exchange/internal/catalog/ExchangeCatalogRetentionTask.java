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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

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
 * Nightly purge of the catalogue snapshot versions superseded more than seven days ago, with their
 * pages (REQ-CATX-007).
 */
@Component
@ConditionalOnProperty(
    prefix = "app.exchange.catalog-snapshot",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
@Slf4j
@RequiredArgsConstructor
public class ExchangeCatalogRetentionTask {

  private final ExchangeCatalogVersionRepository versions;
  private final TaskMetrics taskMetrics;
  private final Clock clock;

  /**
   * Deletes the expired versions, publishing the {@code exchange_catalog_snapshot_retention} job
   * metrics; a failure is recorded and swallowed by {@link TaskMetrics}.
   */
  @Scheduled(cron = "${app.exchange.catalog-snapshot.retention-cron:0 40 3 * * *}", zone = "UTC")
  public void purgeExpiredVersions() {
    taskMetrics.recordCounting(ScheduledJob.EXCHANGE_CATALOG_SNAPSHOT_RETENTION, this::purge);
  }

  /**
   * Runs one purge.
   *
   * @return the number of versions deleted
   */
  private int purge() {
    int deleted =
        versions.deleteSupersededBefore(ExchangeCatalogRetention.purgeCutoff(clock.instant()));
    log.info("Exchange catalogue retention: {} superseded snapshot versions purged.", deleted);
    return deleted;
  }

  /**
   * Publishes {@code basetool_scheduled_job_enabled{task="exchange_catalog_snapshot_retention"} =
   * 1}, so {@code ScheduledJobStale} can tell a disabled purge from one that never succeeded.
   */
  @PostConstruct
  void publishEnabledGauge() {
    taskMetrics.markEnabled(ScheduledJob.EXCHANGE_CATALOG_SNAPSHOT_RETENTION);
  }
}
