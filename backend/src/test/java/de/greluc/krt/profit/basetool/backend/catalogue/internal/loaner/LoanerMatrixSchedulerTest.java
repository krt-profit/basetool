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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.AttemptSchedule;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.AttemptTrigger;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncCoordinator;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.scheduling.support.SimpleTriggerContext;

/**
 * The scheduled read runs when due under the {@code SyncCoordinator} and reads nothing after a
 * "read now" moved it (REQ-HANGAR-024, REQ-OBS-011).
 */
@ExtendWith(MockitoExtension.class)
class LoanerMatrixSchedulerTest {

  @Mock private LoanerMatrixReader reader;
  @Mock private LoanerMatrixAttempts attempts;

  private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
  private final SyncCoordinator coordinator = new SyncCoordinator(1_000);
  private final LoanerMatrixSchedule schedule =
      new LoanerMatrixSchedule(
          new LoanerMatrixProperties(
              "360003093114", Duration.ofDays(7), Duration.ofHours(12), true));
  private LoanerMatrixScheduler scheduler;

  @BeforeEach
  void setUp() {
    scheduler =
        new LoanerMatrixScheduler(
            reader, schedule, attempts, coordinator, new TaskMetrics(metrics), Clock.systemUTC());
  }

  @Test
  void aDueFiringReadsTheArticleAndCountsTheJob() {
    when(attempts.lastAttempt()).thenReturn(null);
    when(reader.read())
        .thenReturn(
            new LoanerMatrixReadResultDto(
                LoanerMatrixReadOutcome.NEW_REVISION, UUID.randomUUID(), "stamp", 52));

    fire();

    verify(reader).read();
    assertThat(executions(MetricNames.OUTCOME_SUCCESS)).isEqualTo(1);
  }

  @Test
  void aFiringAfterAReadNowMovedTheReadReadsNothing() {
    when(attempts.lastAttempt())
        .thenReturn(
            new AttemptSchedule.LastAttempt(
                UUID.randomUUID(), Instant.now().minus(Duration.ofHours(1))));

    fire();

    verify(reader, never()).read();
    assertThat(executions(MetricNames.OUTCOME_SUCCESS)).isZero();
  }

  @Test
  void aFailedReadIsCountedAndDoesNotEscapeTheScheduler() {
    when(attempts.lastAttempt()).thenReturn(null);
    when(reader.read()).thenThrow(new LoanerArticleReadException("down", null));

    assertThatCode(this::fire).doesNotThrowAnyException();

    assertThat(executions(MetricNames.OUTCOME_FAILURE)).isEqualTo(1);
  }

  @Test
  void aFiringWhileAnotherSyncHoldsTheLockWaitsAndThenReads() throws InterruptedException {
    when(attempts.lastAttempt()).thenReturn(null);
    when(reader.read())
        .thenReturn(LoanerMatrixReadResultDto.without(LoanerMatrixReadOutcome.FAILED));
    CountDownLatch held = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Thread holder =
        Thread.ofVirtual()
            .start(() ->
                coordinator.runExclusively(
                    "UEX",
                    () -> {
                      held.countDown();
                      awaitQuietly(release);
                    }));
    assertThat(held.await(5, TimeUnit.SECONDS)).as("the other sync holds the lock").isTrue();

    Thread firing = Thread.ofVirtual().start(this::fire);

    verify(reader, after(200).never()).read();
    release.countDown();
    holder.join();
    firing.join();
    verify(reader).read();
  }

  @Test
  void theTaskIsRegisteredWithTheLoanerMatrixTrigger() {
    ScheduledTaskRegistrar registrar = new ScheduledTaskRegistrar();

    scheduler.configureTasks(registrar);

    assertThat(registrar.getTriggerTaskList()).hasSize(1);
    assertThat(registrar.getTriggerTaskList().getFirst().getTrigger())
        .isInstanceOf(AttemptTrigger.class);
  }

  @Test
  void theTriggerPlacesTheReadFromTheLastAttemptOnTheSchedulersClock() {
    AttemptSchedule.LastAttempt last =
        new AttemptSchedule.LastAttempt(UUID.randomUUID(), Instant.parse("2026-11-20T08:00:00Z"));
    when(attempts.lastAttempt()).thenReturn(last);
    AttemptTrigger trigger =
        new AttemptTrigger(schedule, attempts::lastAttempt, RandomGenerator.getDefault());

    Instant next =
        trigger.nextExecution(
            new SimpleTriggerContext(
                Clock.fixed(Instant.parse("2026-11-22T08:00:00Z"), ZoneOffset.UTC)));

    assertThat(next).isEqualTo(schedule.regularNext(last));
  }

  @Test
  void theEnabledGaugeIsPublished() {
    scheduler.publishEnabledGauge();

    assertThat(
            metrics
                .get(MetricNames.SCHEDULED_JOB_ENABLED)
                .tag(MetricNames.TAG_JOB, ScheduledJob.LOANER_MATRIX_SYNC.label())
                .gauge()
                .value())
        .isEqualTo(1.0);
  }

  private void fire() {
    ScheduledTaskRegistrar registrar = new ScheduledTaskRegistrar();
    scheduler.configureTasks(registrar);
    registrar.getTriggerTaskList().getFirst().getRunnable().run();
  }

  /**
   * Waits until the test releases the held lock, keeping the interrupt flag when interrupted.
   *
   * @param release the latch the test counts down to release the lock
   */
  private static void awaitQuietly(CountDownLatch release) {
    try {
      release.await(5, TimeUnit.SECONDS);
    } catch (InterruptedException _) {
      Thread.currentThread().interrupt();
    }
  }

  private double executions(String outcome) {
    Counter counter =
        metrics
            .find(MetricNames.SCHEDULED_JOB_EXECUTIONS)
            .tag(MetricNames.TAG_JOB, ScheduledJob.LOANER_MATRIX_SYNC.label())
            .tag(MetricNames.TAG_OUTCOME, outcome)
            .counter();
    return counter == null ? 0 : counter.count();
  }
}
