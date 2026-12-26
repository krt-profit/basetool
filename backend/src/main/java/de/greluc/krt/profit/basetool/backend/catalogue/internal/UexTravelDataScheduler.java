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

import de.greluc.krt.profit.basetool.backend.platform.api.AsyncConfig;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import jakarta.annotation.PostConstruct;
import java.util.function.IntSupplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the UEX jobs that supply travel distances and paths, each on its own schedule of one run per
 * {@code krt.uex.scheduler-delay} (default 24 h) and whatever the route tool's switch says
 * (REQ-TRADE-169).
 *
 * <p>They bind UEX ids to the orbits and systems the {@link UexScheduler} sweep stores, so their
 * first run starts {@code krt.uex.travel-data-initial-delay} (default 10 min) after the boot and
 * then waits for a running sweep through the {@link SyncCoordinator}.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    prefix = "krt.uex",
    name = "scheduler-enabled",
    havingValue = "true",
    matchIfMissing = true)
public class UexTravelDataScheduler {

  private final UexJumpPointSyncService jumpPoints;
  private final UexOrbitDistanceSyncService orbitDistances;
  private final SyncCoordinator syncCoordinator;
  private final SyncRunService syncRuns;
  private final TaskMetrics taskMetrics;

  /** Replaces the system graph with the jump points UEX lists (REQ-TRADE-028). */
  @Async(AsyncConfig.UEX_EXECUTOR)
  @Scheduled(
      fixedDelayString = "${krt.uex.scheduler-delay:86400000}",
      initialDelayString = "${krt.uex.travel-data-initial-delay:600000}")
  public void syncJumpPoints() {
    run(
        "UEX jump points",
        ScheduledJob.UEX_JUMP_POINT_SYNC,
        SyncAggregate.JUMP_POINT,
        jumpPoints::syncJumpPoints);
  }

  /** Stores the orbit distances UEX lists between every pair of live systems (REQ-TRADE-010). */
  @Async(AsyncConfig.UEX_EXECUTOR)
  @Scheduled(
      fixedDelayString = "${krt.uex.scheduler-delay:86400000}",
      initialDelayString = "${krt.uex.travel-data-initial-delay:600000}")
  public void syncOrbitDistances() {
    run(
        "UEX orbit distances",
        ScheduledJob.UEX_DISTANCE_SYNC,
        SyncAggregate.ORBIT_DISTANCE,
        orbitDistances::syncOrbitDistances);
  }

  /** Publishes {@code basetool_scheduled_job_enabled = 1} for each job of this scheduler. */
  @PostConstruct
  void publishEnabledGauges() {
    taskMetrics.markEnabled(ScheduledJob.UEX_JUMP_POINT_SYNC);
    taskMetrics.markEnabled(ScheduledJob.UEX_DISTANCE_SYNC);
  }

  private void run(
      @NotNull String lockLabel,
      @NotNull ScheduledJob job,
      @NotNull SyncAggregate aggregate,
      @NotNull IntSupplier sync) {
    syncCoordinator.runExclusively(
        lockLabel,
        () ->
            taskMetrics.recordCounting(
                job,
                () -> {
                  SyncRunService.Result result =
                      syncRuns.run(SyncSourceSystem.UEX, aggregate, null, sync);
                  result.requireComplete(aggregate);
                  return result.count();
                }));
  }
}
