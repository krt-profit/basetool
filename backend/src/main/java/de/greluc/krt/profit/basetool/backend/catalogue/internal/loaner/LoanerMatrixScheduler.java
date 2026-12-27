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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.AttemptJob;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncCoordinator;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import jakarta.annotation.PostConstruct;
import java.time.Clock;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

/**
 * Schedules the weekly read of the RSI loaner article as an {@link AttemptJob} (REQ-HANGAR-024). A
 * "read now" since a firing was placed moves the read a week past it.
 */
@Component
@ConditionalOnProperty(
    prefix = "krt.loaner-matrix",
    name = "scheduler-enabled",
    havingValue = "true",
    matchIfMissing = true)
public class LoanerMatrixScheduler implements SchedulingConfigurer {

  /** The holder name the {@link SyncCoordinator} logs. */
  static final String LOCK_LABEL = "RSI loaner matrix";

  private final LoanerMatrixReader reader;
  private final TaskMetrics taskMetrics;
  private final AttemptJob job;

  /**
   * Sets up the job.
   *
   * @param reader reads the article
   * @param schedule places the reads
   * @param attempts the recorded reads
   * @param syncCoordinator keeps the read apart from the syncs
   * @param taskMetrics counts the reads
   * @param clock tells whether a read is due
   */
  LoanerMatrixScheduler(
      @NotNull LoanerMatrixReader reader,
      @NotNull LoanerMatrixSchedule schedule,
      @NotNull LoanerMatrixAttempts attempts,
      @NotNull SyncCoordinator syncCoordinator,
      @NotNull TaskMetrics taskMetrics,
      @NotNull Clock clock) {
    this.reader = reader;
    this.taskMetrics = taskMetrics;
    this.job = new AttemptJob(LOCK_LABEL, schedule, attempts::lastAttempt, syncCoordinator, clock);
  }

  /**
   * Registers the trigger task.
   *
   * @param registrar the application's scheduled-task registrar
   */
  @Override
  public void configureTasks(@NotNull ScheduledTaskRegistrar registrar) {
    job.register(registrar, this::read);
  }

  /** Reads the article when the read is due. */
  void readIfDue() {
    job.runIfDue(this::read);
  }

  private void read() {
    taskMetrics.recordCounting(ScheduledJob.LOANER_MATRIX_SYNC, () -> reader.read().rows());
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
