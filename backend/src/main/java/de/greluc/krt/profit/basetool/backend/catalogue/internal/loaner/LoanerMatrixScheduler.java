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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.AttemptTrigger;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncCoordinator;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import jakarta.annotation.PostConstruct;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.random.RandomGenerator;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

/**
 * Schedules the weekly read of the RSI loaner article with an {@link AttemptTrigger} and runs it
 * under the {@link SyncCoordinator}, waiting for a running sync (REQ-HANGAR-024).
 *
 * <p>A firing reads only when the read is due and no firing of its own is still waiting or reading:
 * a "read now" since the trigger placed the firing moves the read a week past it.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    prefix = "krt.loaner-matrix",
    name = "scheduler-enabled",
    havingValue = "true",
    matchIfMissing = true)
public class LoanerMatrixScheduler implements SchedulingConfigurer {

  /** The holder name the {@link SyncCoordinator} logs. */
  static final String LOCK_LABEL = "RSI loaner matrix";

  private final LoanerMatrixReader reader;
  private final LoanerMatrixSchedule schedule;
  private final LoanerMatrixAttempts attempts;
  private final SyncCoordinator syncCoordinator;
  private final TaskMetrics taskMetrics;
  private final AtomicBoolean firing = new AtomicBoolean();
  private final Clock clock;

  /**
   * Registers the trigger task.
   *
   * @param registrar the application's scheduled-task registrar
   */
  @Override
  public void configureTasks(@NotNull ScheduledTaskRegistrar registrar) {
    registrar.addTriggerTask(
        this::readIfDue,
        new AttemptTrigger(schedule, attempts::lastAttempt, RandomGenerator.getDefault()));
  }

  /**
   * Reads the article when the read is due, rechecking that under the lock; a firing while an
   * earlier one still waits or reads does nothing.
   */
  void readIfDue() {
    if (!firing.compareAndSet(false, true)) {
      return;
    }
    try {
      if (!schedule.due(attempts.lastAttempt(), clock.instant())) {
        return;
      }
      syncCoordinator.runExclusively(
          LOCK_LABEL,
          () -> {
            if (schedule.due(attempts.lastAttempt(), clock.instant())) {
              taskMetrics.recordCounting(
                  ScheduledJob.LOANER_MATRIX_SYNC, () -> reader.read().rows());
            }
          });
    } finally {
      firing.set(false);
    }
  }

  /**
   * Publishes {@code basetool_scheduled_job_enabled{task="loaner_matrix_sync"} = 1}; a disabled
   * read creates no bean and publishes nothing, which the start-up guard of {@code
   * LoanerMatrixReadStale} reads.
   */
  @PostConstruct
  void publishEnabledGauge() {
    taskMetrics.markEnabled(ScheduledJob.LOANER_MATRIX_SYNC);
  }
}
