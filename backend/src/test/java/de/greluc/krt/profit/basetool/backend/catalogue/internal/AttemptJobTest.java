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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.scheduling.Trigger;
import org.springframework.scheduling.concurrent.SimpleAsyncTaskScheduler;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.scheduling.config.TriggerTask;
import org.springframework.scheduling.support.SimpleTriggerContext;

/**
 * A job runs once an interval on the scheduler with virtual threads, which asks for the next firing
 * while the run still goes (REQ-TRADE-198, REQ-HANGAR-024).
 */
class AttemptJobTest {

  private static final Duration PATIENCE = Duration.ofSeconds(20);
  private static final Duration INTERVAL = Duration.ofHours(6);
  private static final Duration SPREAD = Duration.ofHours(1);
  private static final Duration EARLIEST = INTERVAL.minus(SPREAD);

  private final FastClock clock = new FastClock();
  private final AttemptSchedule schedule = new AttemptSchedule(INTERVAL, SPREAD);
  private final AtomicReference<AttemptSchedule.LastAttempt> last = new AtomicReference<>();
  private final SyncCoordinator coordinator = new SyncCoordinator(PATIENCE.toMillis());
  private final AtomicInteger placed = new AtomicInteger();
  private final AtomicInteger fired = new AtomicInteger();
  private final List<Instant> starts = new CopyOnWriteArrayList<>();
  private SimpleAsyncTaskScheduler scheduler;

  @BeforeEach
  void setUp() {
    scheduler = new SimpleAsyncTaskScheduler();
    scheduler.setVirtualThreads(true);
  }

  @AfterEach
  void tearDown() {
    scheduler.close();
  }

  @Test
  @DisplayName("complete runs keep the interval although the next firing is placed during a run")
  void completeRunsKeepTheInterval() {
    schedule(job(last::get), this::completeRun);

    await().atMost(PATIENCE).until(() -> starts.size() >= 4);

    for (int run = 1; run < starts.size(); run++) {
      assertThat(Duration.between(starts.get(run - 1), starts.get(run)))
          .isGreaterThanOrEqualTo(EARLIEST);
    }
  }

  @Test
  @DisplayName("an incomplete run is followed by another before the interval has passed")
  void anIncompleteRunIsRepeatedSoon() {
    schedule(
        job(last::get),
        () -> {
          awaitTheNextPlacing();
          starts.add(clock.instant());
        });

    await().atMost(PATIENCE).until(() -> starts.size() >= 3);
  }

  @Test
  @DisplayName("a last attempt that cannot be read puts the next run off and does not end the job")
  void anUnreadableLastAttemptDoesNotEndTheJob() {
    AtomicInteger reads = new AtomicInteger();
    schedule(
        job(() -> {
          int read = reads.incrementAndGet();
          if (read > 1 && read < 6) {
            throw new TransientDataAccessResourceException("no connection");
          }
          return last.get();
        }),
        this::completeRun);

    await().atMost(PATIENCE).until(() -> starts.size() >= 2);
  }

  @Test
  @DisplayName("the trigger places the firing 5 to 60 minutes ahead when it cannot read")
  void theTriggerPlacesACatchUpWhenItCannotRead() {
    Instant now = Instant.parse("2954-06-15T12:00:00Z");
    AttemptTrigger trigger =
        new AttemptTrigger(
            schedule,
            () -> {
              throw new TransientDataAccessResourceException("no connection");
            },
            RandomGenerator.getDefault());

    assertThat(trigger.nextExecution(new SimpleTriggerContext(Clock.fixed(now, ZoneOffset.UTC))))
        .isBetween(now.plus(Duration.ofMinutes(5)), now.plus(Duration.ofMinutes(60)));
  }

  @Test
  @DisplayName("a firing while an earlier one waits for a sync ends at once")
  void aFiringDuringAWaitingOneEndsAtOnce() throws InterruptedException {
    AtomicInteger reads = new AtomicInteger();
    AttemptJob job =
        job(() -> {
          reads.incrementAndGet();
          return last.get();
        });
    CountDownLatch release = holdTheLock();
    Thread waiting = Thread.ofVirtual().start(() -> job.runIfDue(this::recordStart));
    await().atMost(PATIENCE).until(() -> reads.get() == 1);

    assertTimeoutPreemptively(Duration.ofSeconds(5), () -> job.runIfDue(this::recordStart));

    assertThat(starts).isEmpty();
    release.countDown();
    waiting.join();
    assertThat(starts).hasSize(1);
  }

  @Test
  @DisplayName("a firing that is no longer due once the sync has finished does not run")
  void aFiringRechecksUnderTheLock() throws InterruptedException {
    AtomicInteger reads = new AtomicInteger();
    AttemptJob job =
        job(() -> {
          reads.incrementAndGet();
          return last.get();
        });
    CountDownLatch release = holdTheLock();
    Thread waiting = Thread.ofVirtual().start(() -> job.runIfDue(this::recordStart));
    await().atMost(PATIENCE).until(() -> reads.get() == 1);

    last.set(new AttemptSchedule.LastAttempt(UUID.randomUUID(), clock.instant()));
    release.countDown();
    waiting.join();

    assertThat(starts).isEmpty();
  }

  @Test
  @DisplayName("a run that throws lets the next firing run")
  void aRunThatThrowsLetsTheNextFiringRun() {
    AttemptJob job = job(last::get);

    assertThatThrownBy(() ->
            job.runIfDue(() -> {
              throw new IllegalStateException("down");
            }))
        .isInstanceOf(IllegalStateException.class);
    job.runIfDue(this::recordStart);

    assertThat(starts).hasSize(1);
  }

  private AttemptJob job(@NotNull Supplier<AttemptSchedule.@Nullable LastAttempt> lastAttempt) {
    return new AttemptJob("test job", schedule, lastAttempt, coordinator, clock);
  }

  private void schedule(@NotNull AttemptJob job, @NotNull Runnable run) {
    ScheduledTaskRegistrar registrar = new ScheduledTaskRegistrar();
    job.register(registrar, run);
    TriggerTask task = registrar.getTriggerTaskList().getFirst();
    scheduler.schedule(
        () -> {
          fired.incrementAndGet();
          task.getRunnable().run();
        },
        counted(clock.realTime(task.getTrigger())));
  }

  private Trigger counted(@NotNull Trigger trigger) {
    return context -> {
      Instant next = trigger.nextExecution(context);
      placed.incrementAndGet();
      return next;
    };
  }

  private void completeRun() {
    Instant start = clock.instant();
    awaitTheNextPlacing();
    starts.add(start);
    last.set(new AttemptSchedule.LastAttempt(UUID.randomUUID(), start));
  }

  private void recordStart() {
    starts.add(clock.instant());
  }

  private void awaitTheNextPlacing() {
    int firing = fired.get();
    await()
        .pollDelay(Duration.ZERO)
        .pollInterval(Duration.ofMillis(1))
        .atMost(PATIENCE)
        .until(() -> placed.get() > firing);
  }

  private CountDownLatch holdTheLock() throws InterruptedException {
    CountDownLatch held = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Thread.ofVirtual()
        .start(() ->
            coordinator.runExclusively(
                "another sync",
                () -> {
                  held.countDown();
                  awaitQuietly(release);
                }));
    assertThat(held.await(PATIENCE.toSeconds(), TimeUnit.SECONDS)).isTrue();
    return release;
  }

  private static void awaitQuietly(@NotNull CountDownLatch release) {
    try {
      release.await(PATIENCE.toSeconds(), TimeUnit.SECONDS);
    } catch (InterruptedException _) {
      Thread.currentThread().interrupt();
    }
  }

  /** A clock on which an hour passes in a tenth of a second. */
  private static final class FastClock extends Clock {

    private static final long SPEED = 36_000;

    private final Instant start = Instant.parse("2954-06-15T12:00:00Z");
    private final long startNanos = System.nanoTime();

    @Override
    public Instant instant() {
      return start.plusNanos((System.nanoTime() - startNanos) * SPEED);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      throw new UnsupportedOperationException();
    }

    /** Lets a trigger place its firings on this clock and the scheduler wait in real time. */
    private Trigger realTime(@NotNull Trigger trigger) {
      return context -> {
        Instant next = trigger.nextExecution(new SimpleTriggerContext(this));
        return next == null
            ? null
            : context.getClock().instant().plus(Duration.between(instant(), next).dividedBy(SPEED));
      };
    }
  }
}
