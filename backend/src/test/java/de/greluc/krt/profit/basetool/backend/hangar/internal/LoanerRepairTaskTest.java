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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * The daily loaner repair run as a scheduled job (REQ-HANGAR-036, REQ-OBS-011): it records as
 * {@code loaner_reconcile} with the members it checked as items, records a failed run and publishes
 * its enabled gauge for {@code ScheduledJobStale}.
 */
@ExtendWith(MockitoExtension.class)
class LoanerRepairTaskTest {

  private static final String TASK = "loaner_reconcile";

  @Mock private LoanerRepairRun run;

  private SimpleMeterRegistry registry;
  private LoanerRepairTask task;

  @BeforeEach
  void setUp() {
    registry = new SimpleMeterRegistry();
    task = new LoanerRepairTask(run, new TaskMetrics(registry));
  }

  @Test
  void aRunRecordsTheRepairJobWithTheMembersItCheckedAsItems() {
    when(run.repairAll()).thenReturn(4);

    task.repair();

    assertThat(counter(MetricNames.SCHEDULED_JOB_EXECUTIONS, MetricNames.OUTCOME_SUCCESS))
        .isEqualTo(1.0);
    assertThat(
            registry.get(MetricNames.SCHEDULED_JOB_ITEMS).tag(MetricNames.TAG_JOB, TASK).counter())
        .extracting(Counter::count)
        .isEqualTo(4.0);
    assertThat(
            registry
                .get(MetricNames.SCHEDULED_JOB_LAST_SUCCESS)
                .tag(MetricNames.TAG_JOB, TASK)
                .gauge())
        .extracting(Gauge::value)
        .isNotEqualTo(0.0);
  }

  @Test
  void aRunWithAFailedMemberIsRecordedAsAFailure() {
    when(run.repairAll()).thenThrow(new IllegalStateException("1 member(s)' loaners failed"));

    task.repair();

    assertThat(counter(MetricNames.SCHEDULED_JOB_EXECUTIONS, MetricNames.OUTCOME_FAILURE))
        .isEqualTo(1.0);
    assertThat(
            registry
                .find(MetricNames.SCHEDULED_JOB_LAST_SUCCESS)
                .tag(MetricNames.TAG_JOB, TASK)
                .gauge())
        .as("a failed run never succeeded")
        .isNull();
  }

  @Test
  void theTaskPublishesItsEnabledGauge() {
    task.publishEnabledGauge();

    assertThat(
            registry.get(MetricNames.SCHEDULED_JOB_ENABLED).tag(MetricNames.TAG_JOB, TASK).gauge())
        .extracting(Gauge::value)
        .isEqualTo(1.0);
  }

  /**
   * Reads one executions counter of the repair job.
   *
   * @param name the counter's name
   * @param outcome the outcome tag value
   * @return the count, {@code 0} when the counter was never registered
   */
  private double counter(@NotNull String name, @NotNull String outcome) {
    Counter counter =
        registry
            .find(name)
            .tag(MetricNames.TAG_JOB, TASK)
            .tag(MetricNames.TAG_OUTCOME, outcome)
            .counter();
    return counter == null ? 0.0 : counter.count();
  }
}
