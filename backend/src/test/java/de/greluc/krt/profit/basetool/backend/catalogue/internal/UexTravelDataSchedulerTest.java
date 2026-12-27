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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.function.IntSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit tests for {@link UexTravelDataScheduler}: each job runs as a recorded attempt of its own
 * slice and publishes its executions, duration, items and enabled gauge (REQ-TRADE-169,
 * REQ-TRADE-177).
 */
@ExtendWith(MockitoExtension.class)
class UexTravelDataSchedulerTest {

  private static final long LOCK_WAIT_MILLIS = 1_000;
  private static final String JUMP_POINTS = "uex_jump_point_sync";
  private static final String DISTANCES = "uex_distance_sync";

  @Mock private UexJumpPointSyncService jumpPoints;
  @Mock private UexOrbitDistanceSyncService orbitDistances;
  @Mock private SyncRunService syncRuns;

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private UexTravelDataScheduler scheduler;

  @BeforeEach
  void setUp() {
    TaskMetrics metrics = new TaskMetrics(registry);
    scheduler =
        new UexTravelDataScheduler(
            jumpPoints,
            orbitDistances,
            new UexJobRunner(new SyncCoordinator(LOCK_WAIT_MILLIS), syncRuns, metrics),
            metrics);
    lenient()
        .when(syncRuns.run(any(), any(), any(), any()))
        .thenAnswer(invocation ->
            new SyncRunService.Result(
                ((IntSupplier) invocation.getArgument(3)).getAsInt(), SyncRunStatus.SUCCESS));
  }

  @Test
  @DisplayName("the jump-point job records its run, its executions, duration and stored edges")
  void theJumpPointJobPublishesItsMetrics() {
    when(jumpPoints.syncJumpPoints()).thenReturn(6);

    scheduler.syncJumpPoints();

    verify(syncRuns).run(eq(SyncSourceSystem.UEX), eq(SyncAggregate.JUMP_POINT), isNull(), any());
    assertRunPublished(JUMP_POINTS, 6);
  }

  @Test
  @DisplayName("the distance job records its run, its executions, duration and stored distances")
  void theDistanceJobPublishesItsMetrics() {
    when(orbitDistances.syncOrbitDistances()).thenReturn(1_374);

    scheduler.syncOrbitDistances();

    verify(syncRuns)
        .run(eq(SyncSourceSystem.UEX), eq(SyncAggregate.ORBIT_DISTANCE), isNull(), any());
    assertRunPublished(DISTANCES, 1_374);
  }

  @Test
  @DisplayName("a failing run is recorded as a failure and does not escape the job")
  void aFailingRunIsRecorded() {
    when(jumpPoints.syncJumpPoints()).thenThrow(new IllegalStateException("UEX 500"));

    scheduler.syncJumpPoints();

    assertThat(executions(JUMP_POINTS, MetricNames.OUTCOME_FAILURE)).isEqualTo(1);
    assertThat(executions(JUMP_POINTS, MetricNames.OUTCOME_SUCCESS)).isZero();
  }

  @Test
  @DisplayName("a partially applied run counts as a failure")
  void aPartialRunIsAFailure() {
    doReturn(new SyncRunService.Result(1, SyncRunStatus.PARTIAL))
        .when(syncRuns)
        .run(any(), any(), any(), any());

    scheduler.syncJumpPoints();

    assertThat(executions(JUMP_POINTS, MetricNames.OUTCOME_FAILURE)).isEqualTo(1);
  }

  @Test
  @DisplayName("each job publishes its enabled gauge")
  void publishesTheEnabledGauges() {
    scheduler.publishEnabledGauges();

    assertThat(List.of(JUMP_POINTS, DISTANCES))
        .allSatisfy(job ->
            assertThat(
                    registry
                        .get(MetricNames.SCHEDULED_JOB_ENABLED)
                        .tag(MetricNames.TAG_JOB, job)
                        .gauge()
                        .value())
                .isEqualTo(1));
  }

  private void assertRunPublished(String job, int items) {
    assertThat(executions(job, MetricNames.OUTCOME_SUCCESS)).isEqualTo(1);
    assertThat(
            registry
                .get(MetricNames.SCHEDULED_JOB_DURATION)
                .tag(MetricNames.TAG_JOB, job)
                .timer()
                .count())
        .isEqualTo(1);
    assertThat(
            registry
                .get(MetricNames.SCHEDULED_JOB_ITEMS)
                .tag(MetricNames.TAG_JOB, job)
                .counter()
                .count())
        .isEqualTo(items);
  }

  private double executions(String job, String outcome) {
    Counter counter =
        registry
            .find(MetricNames.SCHEDULED_JOB_EXECUTIONS)
            .tag(MetricNames.TAG_JOB, job)
            .tag(MetricNames.TAG_OUTCOME, outcome)
            .counter();
    return counter == null ? 0 : counter.count();
  }
}
