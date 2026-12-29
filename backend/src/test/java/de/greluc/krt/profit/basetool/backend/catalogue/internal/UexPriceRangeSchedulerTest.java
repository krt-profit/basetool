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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.scheduling.config.TriggerTask;
import org.springframework.scheduling.support.SimpleTriggerContext;

/**
 * The range job runs about every six hours from its last complete run, soon again after a failed
 * one, and publishes its metrics (REQ-TRADE-177, REQ-TRADE-198).
 */
@ExtendWith(MockitoExtension.class)
class UexPriceRangeSchedulerTest {

  private static final String JOB = "uex_price_range_sync";
  private static final Instant LAST_START = Instant.parse("2954-06-15T12:00:00Z");
  private static final List<SyncRunStatus> COMPLETE =
      List.of(SyncRunStatus.SUCCESS, SyncRunStatus.UNCHANGED);

  @Mock private UexPriceRangeSyncService ranges;
  @Mock private SyncRunService syncRuns;
  @Mock private ExternalSyncRunRepository runs;

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private UexPriceRangeScheduler scheduler;
  private SyncRunStatus outcome = SyncRunStatus.SUCCESS;

  @BeforeEach
  void setUp() {
    TaskMetrics metrics = new TaskMetrics(registry);
    SyncCoordinator coordinator = new SyncCoordinator(1_000);
    scheduler =
        new UexPriceRangeScheduler(
            ranges,
            new UexJobRunner(coordinator, syncRuns, metrics),
            runs,
            BoundProperties.defaults(PriceRangeProperties.class),
            coordinator,
            metrics,
            Clock.fixed(LAST_START.plus(Duration.ofHours(4)), ZoneOffset.UTC));
    lenient()
        .when(syncRuns.run(any(), any(), any(), any()))
        .thenAnswer(invocation ->
            new SyncRunService.Result(
                ((IntSupplier) invocation.getArgument(3)).getAsInt(), outcome));
  }

  @Test
  void aRunIsRecordedForItsSliceAndCountsTheStoredRanges() {
    when(ranges.syncPriceRanges()).thenReturn(2_609);

    fire();

    verify(syncRuns)
        .run(eq(SyncSourceSystem.UEX), eq(SyncAggregate.COMMODITY_PRICE_RANGE), isNull(), any());
    assertThat(executions(MetricNames.OUTCOME_SUCCESS)).isEqualTo(1);
    assertThat(
            registry
                .get(MetricNames.SCHEDULED_JOB_ITEMS)
                .tag(MetricNames.TAG_JOB, JOB)
                .counter()
                .count())
        .isEqualTo(2_609);
  }

  @Test
  void anIncompleteRunIsAFailure() {
    outcome = SyncRunStatus.PARTIAL;

    fire();

    assertThat(executions(MetricNames.OUTCOME_FAILURE)).isEqualTo(1);
    assertThat(registry.find(MetricNames.SCHEDULED_JOB_LAST_SUCCESS).gauge()).isNull();
  }

  @Test
  void aFiringSoonAfterACompleteRunReadsNothing() {
    when(runs.findFirstBySourceSystemAndAggregateAndStatusInOrderByStartedAtDesc(
            SyncSourceSystem.UEX, SyncAggregate.COMMODITY_PRICE_RANGE, COMPLETE))
        .thenReturn(Optional.of(completeRun()));

    fire();

    verifyNoInteractions(ranges, syncRuns);
  }

  @Test
  void theNextRunFallsFiveToSevenHoursAfterTheLastCompleteOne() {
    when(runs.findFirstBySourceSystemAndAggregateAndStatusInOrderByStartedAtDesc(
            SyncSourceSystem.UEX, SyncAggregate.COMMODITY_PRICE_RANGE, COMPLETE))
        .thenReturn(Optional.of(completeRun()));

    assertThat(nextRunAt(LAST_START.plusSeconds(60)))
        .isBetween(LAST_START.plus(Duration.ofHours(5)), LAST_START.plus(Duration.ofHours(7)));
  }

  @Test
  void aRunThatIsOverdueFollowsWithinTheHour() {
    when(runs.findFirstBySourceSystemAndAggregateAndStatusInOrderByStartedAtDesc(
            SyncSourceSystem.UEX, SyncAggregate.COMMODITY_PRICE_RANGE, COMPLETE))
        .thenReturn(Optional.of(completeRun()));
    Instant now = LAST_START.plus(Duration.ofHours(8));

    assertThat(nextRunAt(now))
        .isBetween(now.plus(Duration.ofMinutes(5)), now.plus(Duration.ofMinutes(60)));
  }

  @Test
  void theJobPublishesItsEnabledGauge() {
    scheduler.publishEnabledGauge();

    assertThat(
            registry
                .get(MetricNames.SCHEDULED_JOB_ENABLED)
                .tag(MetricNames.TAG_JOB, JOB)
                .gauge()
                .value())
        .isEqualTo(1);
  }

  @ParameterizedTest
  @CsvSource({"PT59M, PT1M", "PT6H, PT3H"})
  void aScheduleThatFloodsUexOrOverlapsRefusesTheStart(String interval, String spread) {
    new ApplicationContextRunner()
        .withUserConfiguration(Settings.class)
        .withPropertyValues(
            Map.of(
                    "traderoute.price-ranges.interval",
                    interval,
                    "traderoute.price-ranges.spread",
                    spread)
                .entrySet()
                .stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .toArray(String[]::new))
        .run(context -> assertThat(context).hasFailed());
  }

  private void fire() {
    task().getRunnable().run();
  }

  private Instant nextRunAt(Instant now) {
    return task()
        .getTrigger()
        .nextExecution(new SimpleTriggerContext(Clock.fixed(now, ZoneOffset.UTC)));
  }

  private TriggerTask task() {
    ScheduledTaskRegistrar registrar = new ScheduledTaskRegistrar();
    scheduler.configureTasks(registrar);
    assertThat(registrar.getTriggerTaskList()).hasSize(1);
    return registrar.getTriggerTaskList().getFirst();
  }

  private static ExternalSyncRun completeRun() {
    ExternalSyncRun run = new ExternalSyncRun();
    run.setId(UUID.randomUUID());
    run.setStartedAt(LAST_START);
    return run;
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
  @EnableConfigurationProperties(PriceRangeProperties.class)
  private static final class Settings {}
}
