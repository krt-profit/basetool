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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import jakarta.annotation.PostConstruct;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Nightly purge of the exchange change feed's entries, and so its tombstones, of the exchange write
 * journal and of the ended bulk undo runs past their retention of {@code
 * app.exchange.change-retention.max-age} (default 90 days, REQ-XCH-013, REQ-XCH-022, REQ-XCH-034),
 * then of the refinery-order keys of gone orders neither of the two refers to any more, and of the
 * writes kept under their idempotency key past {@code
 * app.exchange.change-retention.keyed-write-max-age} (default 7 days, REQ-XCH-045).
 */
@Component
@ConditionalOnProperty(
    prefix = "app.exchange.change-retention",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
@Slf4j
@RequiredArgsConstructor
public class ExchangeChangeRetentionTask {

  private final ExchangeChangeRetentionService retentionService;
  private final ExchangeJournalService journalService;
  private final ExchangeBulkUndoService bulkUndoService;
  private final ExchangeRefineryOrderKeys refineryOrderKeys;
  private final ExchangeKeyedWrites keyedWrites;
  private final ExchangeChangeRetentionProperties properties;
  private final TaskMetrics taskMetrics;
  private final Clock clock = Clock.systemUTC();

  /**
   * Purges the entries older than the retention, publishing the {@code exchange_change_retention}
   * job metrics; a failure is recorded and swallowed by {@link TaskMetrics}.
   */
  @Scheduled(cron = "${app.exchange.change-retention.cron:0 30 3 * * *}", zone = "UTC")
  public void purgeExpiredChanges() {
    taskMetrics.recordCounting(ScheduledJob.EXCHANGE_CHANGE_RETENTION, this::purge);
  }

  /**
   * Runs one purge.
   *
   * @return the number of change entries, journal entries, bulk undo runs, refinery-order keys and
   *     keyed writes deleted
   */
  private int purge() {
    Instant now = clock.instant();
    Instant cutoff = now.minus(properties.maxAge());
    int changes = retentionService.purgeOlderThan(cutoff, now);
    int writes = journalService.purgeRecordedBefore(cutoff);
    int runs = bulkUndoService.purgeFinishedBefore(cutoff);
    int keys = refineryOrderKeys.purgeUnreferenced();
    int keyed = keyedWrites.purgeRecordedBefore(now.minus(properties.keyedWriteMaxAge()));
    log.info(
        "Exchange retention: {} change entries, {} journal entries, {} bulk undo runs, {}"
            + " refinery-order keys and {} keyed writes purged.",
        changes,
        writes,
        runs,
        keys,
        keyed);
    return changes + writes + runs + keys + keyed;
  }

  /**
   * Publishes {@code basetool_scheduled_job_enabled{task="exchange_change_retention"} = 1}, so
   * {@code ScheduledJobStale} can tell a disabled purge from one that never succeeded.
   */
  @PostConstruct
  void publishEnabledGauge() {
    taskMetrics.markEnabled(ScheduledJob.EXCHANGE_CHANGE_RETENTION);
  }
}
