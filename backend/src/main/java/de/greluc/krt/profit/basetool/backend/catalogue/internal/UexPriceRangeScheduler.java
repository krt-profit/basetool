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

import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import jakarta.annotation.PostConstruct;
import java.util.List;
import java.util.random.RandomGenerator;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

/**
 * Runs the price range job about every six hours from its last complete run, whatever the route
 * tool's switch says (REQ-TRADE-198).
 *
 * <p>An incomplete run does not move the schedule, so the next one follows within the hour. The
 * trigger places the next run after the current one ended, so the job never overlaps itself.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    prefix = "krt.uex",
    name = "scheduler-enabled",
    havingValue = "true",
    matchIfMissing = true)
public class UexPriceRangeScheduler implements SchedulingConfigurer {

  private final UexPriceRangeSyncService ranges;
  private final UexJobRunner runner;
  private final ExternalSyncRunRepository runs;
  private final PriceRangeProperties properties;
  private final TaskMetrics taskMetrics;

  /**
   * Registers the trigger task.
   *
   * @param registrar the application's scheduled-task registrar
   */
  @Override
  public void configureTasks(@NotNull ScheduledTaskRegistrar registrar) {
    registrar.addTriggerTask(
        this::syncRanges,
        new AttemptTrigger(
            new AttemptSchedule(properties.interval(), properties.spread()),
            this::lastCompleteRun,
            RandomGenerator.getDefault()));
  }

  /** Stores the ranges once a running sync has finished. */
  void syncRanges() {
    runner.run(
        "UEX price ranges",
        ScheduledJob.UEX_PRICE_RANGE_SYNC,
        SyncAggregate.COMMODITY_PRICE_RANGE,
        ranges::syncPriceRanges);
  }

  private AttemptSchedule.@Nullable LastAttempt lastCompleteRun() {
    return runs.findFirstBySourceSystemAndAggregateAndStatusInOrderByStartedAtDesc(
            SyncSourceSystem.UEX,
            SyncAggregate.COMMODITY_PRICE_RANGE,
            List.of(SyncRunStatus.SUCCESS, SyncRunStatus.UNCHANGED))
        .map(run -> new AttemptSchedule.LastAttempt(run.getId(), run.getStartedAt()))
        .orElse(null);
  }

  /** Publishes {@code basetool_scheduled_job_enabled{task="uex_price_range_sync"} = 1}. */
  @PostConstruct
  void publishEnabledGauge() {
    taskMetrics.markEnabled(ScheduledJob.UEX_PRICE_RANGE_SYNC);
  }
}
