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
import java.util.function.IntSupplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Runs a UEX job that syncs one slice on a schedule of its own: under the {@link SyncCoordinator}
 * lock, as a recorded attempt of its slice, and counted as a scheduled job.
 */
@Component
@RequiredArgsConstructor
class UexJobRunner {

  private final SyncCoordinator syncCoordinator;
  private final SyncRunService syncRuns;
  private final TaskMetrics taskMetrics;

  /**
   * Runs the job once a running sync has finished, as {@link #runHoldingLock} does.
   *
   * @param lockLabel the job's name in the lock's log lines
   * @param job the scheduled job it is counted as
   * @param aggregate the slice it writes
   * @param sync fetches and stores the slice, returning the stored rows
   */
  void run(
      @NotNull String lockLabel,
      @NotNull ScheduledJob job,
      @NotNull SyncAggregate aggregate,
      @NotNull IntSupplier sync) {
    syncCoordinator.runExclusively(lockLabel, () -> runHoldingLock(job, aggregate, sync));
  }

  /**
   * Runs the job for a caller that holds the lock. A failed or incomplete run is counted as a
   * failure and does not escape.
   *
   * @param job the scheduled job it is counted as
   * @param aggregate the slice it writes
   * @param sync fetches and stores the slice, returning the stored rows
   */
  void runHoldingLock(
      @NotNull ScheduledJob job, @NotNull SyncAggregate aggregate, @NotNull IntSupplier sync) {
    taskMetrics.recordCounting(
        job,
        () -> {
          SyncRunService.Result result = syncRuns.run(SyncSourceSystem.UEX, aggregate, null, sync);
          result.requireComplete(aggregate);
          return result.count();
        });
  }
}
