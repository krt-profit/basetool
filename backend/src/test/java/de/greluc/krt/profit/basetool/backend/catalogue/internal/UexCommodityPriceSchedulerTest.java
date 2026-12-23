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
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.Map;
import java.util.function.IntSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Unit tests for {@link UexCommodityPriceScheduler}: the price job runs on its own interval as a
 * recorded attempt of its own slice and publishes its metrics (REQ-TRADE-002, REQ-TRADE-177).
 */
@ExtendWith(MockitoExtension.class)
class UexCommodityPriceSchedulerTest {

  private static final String JOB = "uex_price_sync";

  @Mock private UexCommodityPriceSyncService prices;
  @Mock private SyncRunService syncRuns;

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private UexCommodityPriceScheduler scheduler;
  private SyncRunStatus outcome = SyncRunStatus.SUCCESS;

  @BeforeEach
  void setUp() {
    TaskMetrics metrics = new TaskMetrics(registry);
    scheduler =
        new UexCommodityPriceScheduler(
            prices, new UexJobRunner(new SyncCoordinator(1_000), syncRuns, metrics), metrics);
    lenient()
        .when(syncRuns.run(any(), any(), any(), any()))
        .thenAnswer(invocation ->
            new SyncRunService.Result(
                ((IntSupplier) invocation.getArgument(3)).getAsInt(), outcome));
  }

  @Test
  @DisplayName("a run is recorded for the price slice and counts the stored rows")
  void aRunPublishesItsMetrics() {
    when(prices.syncCommodityPrices()).thenReturn(1_512);

    scheduler.syncPrices();

    verify(syncRuns)
        .run(eq(SyncSourceSystem.UEX), eq(SyncAggregate.COMMODITY_PRICE), isNull(), any());
    assertThat(executions(MetricNames.OUTCOME_SUCCESS)).isEqualTo(1);
    assertThat(
            registry
                .get(MetricNames.SCHEDULED_JOB_DURATION)
                .tag(MetricNames.TAG_JOB, JOB)
                .timer()
                .count())
        .isEqualTo(1);
    assertThat(
            registry
                .get(MetricNames.SCHEDULED_JOB_ITEMS)
                .tag(MetricNames.TAG_JOB, JOB)
                .counter()
                .count())
        .isEqualTo(1_512);
  }

  @ParameterizedTest
  @EnumSource(
      value = SyncRunStatus.class,
      names = {"PARTIAL", "FAILED"})
  @DisplayName("a run that did not store every price counts as a failure")
  void anIncompleteRunIsAFailure(SyncRunStatus incomplete) {
    outcome = incomplete;

    scheduler.syncPrices();

    assertThat(executions(MetricNames.OUTCOME_FAILURE)).isEqualTo(1);
    assertThat(registry.find(MetricNames.SCHEDULED_JOB_LAST_SUCCESS).gauge()).isNull();
  }

  @Test
  @DisplayName("the job publishes its enabled gauge")
  void publishesTheEnabledGauge() {
    scheduler.publishEnabledGauge();

    assertThat(
            registry
                .get(MetricNames.SCHEDULED_JOB_ENABLED)
                .tag(MetricNames.TAG_JOB, JOB)
                .gauge()
                .value())
        .isEqualTo(1);
  }

  @Test
  @DisplayName("the schedule reads the validated settings and runs hourly by default")
  void theScheduleReadsTheSettings() throws NoSuchMethodException {
    Scheduled schedule =
        UexCommodityPriceScheduler.class.getMethod("syncPrices").getAnnotation(Scheduled.class);

    assertThat(schedule.fixedDelayString()).isEqualTo("${traderoute.prices.interval:PT1H}");
    assertThat(schedule.initialDelayString()).isEqualTo("${traderoute.prices.initial-delay:PT1M}");
    settings(Map.of())
        .run(context -> {
          CommodityPriceProperties settings = context.getBean(CommodityPriceProperties.class);
          assertThat(settings.interval()).isEqualTo(Duration.ofHours(1));
          assertThat(settings.initialDelay()).isEqualTo(Duration.ofMinutes(1));
        });
  }

  @Test
  @DisplayName("an interval that would flood UEX refuses the start")
  void aTooShortIntervalRefusesTheStart() {
    settings(Map.of("traderoute.prices.interval", "PT4M59S"))
        .run(context -> assertThat(context).hasFailed());
  }

  private static ApplicationContextRunner settings(Map<String, String> values) {
    return new ApplicationContextRunner()
        .withUserConfiguration(Settings.class)
        .withPropertyValues(
            values.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .toArray(String[]::new));
  }

  private double executions(String result) {
    return registry
        .get(MetricNames.SCHEDULED_JOB_EXECUTIONS)
        .tag(MetricNames.TAG_JOB, JOB)
        .tag(MetricNames.TAG_OUTCOME, result)
        .counter()
        .count();
  }

  /** Binds the settings under test. */
  @EnableConfigurationProperties(CommodityPriceProperties.class)
  private static final class Settings {}
}
