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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.datajob.DataJobRuns;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.util.function.IntSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What Prometheus reads of the cleanup of the reports (REQ-TRADE-177). */
class StopRatingCleanupTaskTest {

  private static final String TASK = "{task=\"stop_rating_cleanup\"} ";

  private final PrometheusMeterRegistry registry =
      new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
  private final StopRatingCleanup cleanup = mock(StopRatingCleanup.class);
  private final DataJobRuns runs = mock(DataJobRuns.class);
  private final StopRatingCleanupTask task =
      task(BoundProperties.defaults(TradeRouteProperties.class));

  @BeforeEach
  void setUp() {
    when(runs.recorded(eq(ScheduledJob.STOP_RATING_CLEANUP), any()))
        .thenAnswer(call -> call.<IntSupplier>getArgument(1).getAsInt());
  }

  @Test
  void aRunPublishesItsExecutionDurationItemsAndTheEnabledGauge() {
    when(cleanup.run()).thenReturn(3);

    task.publishEnabledGauge();
    task.deleteEndedReports();

    assertThat(registry.scrape())
        .contains("basetool_scheduled_job_enabled" + TASK + "1.0")
        .contains("basetool_scheduled_job_items_total" + TASK + "3.0")
        .contains("basetool_scheduled_job_duration_seconds_count" + TASK + "1")
        .contains("basetool_scheduled_job_last_success_timestamp_seconds" + TASK)
        .contains(
            "basetool_scheduled_job_executions_total{outcome=\"success\",task=\"stop_rating_cleanup\"}"
                + " 1.0");
  }

  @Test
  void aCleanupSwitchedOffPublishesNoEnabledGaugeSoNoAlertExpectsIt() {
    task(BoundProperties.bind(TradeRouteProperties.class, "ratings.cleanup-cron", "-"))
        .publishEnabledGauge();

    assertThat(registry.scrape()).doesNotContain("basetool_scheduled_job_enabled");
  }

  private StopRatingCleanupTask task(TradeRouteProperties properties) {
    return new StopRatingCleanupTask(cleanup, runs, new TaskMetrics(registry), properties);
  }

  @Test
  void aFailedRunCountsAsFailedAndNotAsASuccess() {
    when(cleanup.run()).thenThrow(new IllegalStateException("planted"));

    task.deleteEndedReports();

    assertThat(registry.scrape())
        .contains(
            "basetool_scheduled_job_executions_total{outcome=\"failure\",task=\"stop_rating_cleanup\"}"
                + " 1.0")
        .doesNotContain("basetool_scheduled_job_last_success_timestamp_seconds" + TASK);
  }
}
