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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Runs computations on this replica: it gives their signs of life, publishes the best result so far
 * once a second, and ends those nobody waits for any more (REQ-TRADE-039, REQ-TRADE-041).
 *
 * <p>It stops before the connections to the store close, so the jobs of a replica that shuts down
 * end as aborted at once.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class RouteRunner implements SmartLifecycle {

  /** How often a lease is renewed, and how often the best result so far is published at most. */
  private static final Duration BEAT = Duration.ofSeconds(1);

  private final RouteJobStore store;
  private final JobLanes lanes;
  private final TradeRouteLiveSync liveSync;
  private final TradeRouteProperties properties;
  private final Clock clock;
  private final ConcurrentMap<UUID, LocalRun> runs = new ConcurrentHashMap<>();
  private final RunRounds leases = new RunRounds("lease renewal");
  private final RunRounds reports = new RunRounds("reporting");

  /** Two threads, so that slow reports delay no lease; empty while stopped. */
  private volatile List<Beat> beats = List.of();

  /**
   * Runs a computation once its place comes up.
   *
   * @param place the place
   * @param run the stored computation
   * @param task what it computes
   */
  void launch(@NotNull JobLane.Place place, @NotNull RouteRun run, @NotNull RouteTask task) {
    LocalRun local = new LocalRun(run, task.fingerprint(), task.work(), place);
    runs.put(run.id(), local);
    place.start(() -> execute(local));
  }

  /**
   * Publishes the best result so far of a computation of this replica.
   *
   * @param runId the computation
   */
  void publish(@NotNull UUID runId) {
    LocalRun local = runs.get(runId);
    if (local != null) {
      publish(local);
    }
  }

  private void publish(@NotNull LocalRun local) {
    if (local.publish(store::save)) {
      announce(local);
    }
  }

  /**
   * Ends a computation of this replica when nobody waits for it any more.
   *
   * @param runId the computation
   */
  void review(@NotNull UUID runId) {
    LocalRun local = runs.get(runId);
    if (local != null) {
      review(local);
    }
  }

  /** A request that joins meanwhile sees the withdrawn fingerprint and computes on its own. */
  private void review(@NotNull LocalRun local) {
    if (store.holders(local.id()).isEmpty()) {
      store.withdraw(local.getFingerprint(), local.id());
      if (store.holders(local.id()).isEmpty()) {
        abandon(local);
        store.forget(local.id());
      }
    }
  }

  /** Gives every computation's sign of life; nothing else may hold this up. */
  void renewLeases() {
    leases.round(
        runs.values(),
        local -> {
          if (!store.renewLease(local.id())) {
            local.loseLease();
          }
        });
  }

  /** Publishes the best result of every computation and ends those nobody waits for. */
  void report() {
    reports.round(
        runs.values(),
        local -> {
          if (local.isLeaseLost()) {
            giveUp(local);
          } else {
            publish(local);
            review(local);
          }
        });
  }

  private void giveUp(@NotNull LocalRun local) {
    if (!local.isOver()) {
      log.warn("Route computation {} lost its lease and ends.", local.id());
    }
    runs.remove(local.id());
  }

  private void abandon(@NotNull LocalRun local) {
    local.change(run -> run, true);
    local.cancel();
    runs.remove(local.id());
  }

  private void execute(@NotNull LocalRun local) {
    boolean done = false;
    try {
      compute(local);
      done = true;
    } catch (RuntimeException e) {
      log.error("Route computation {} failed.", local.id(), e);
    } finally {
      if (!done) {
        abort(local);
      }
    }
  }

  private void compute(@NotNull LocalRun local) {
    boolean started =
        local.change(
            run -> {
              RouteRun running = run.started(clock.instant());
              store.save(running);
              return running;
            },
            false);
    if (!started) {
      return;
    }
    announce(local);
    long start = System.nanoTime();
    long limit = properties.jobs().deadline().toNanos();
    RouteWork.Outcome outcome =
        local
            .getWork()
            .run(local::improve, () -> local.isCancelled() || System.nanoTime() - start >= limit);
    end(
        local,
        outcome.complete() ? RouteJobStatus.COMPLETED : RouteJobStatus.DEADLINE,
        outcome.result(),
        outcome.currentUntil());
  }

  /** Ends a computation without a result; an unreachable store lets its lease run out instead. */
  private void abort(@NotNull LocalRun local) {
    try {
      end(local, RouteJobStatus.ABORTED, null, Instant.MIN);
    } catch (RuntimeException e) {
      log.warn("Could not store the end of route computation {}.", local.id(), e);
    }
  }

  private void end(
      @NotNull LocalRun local,
      @NotNull RouteJobStatus how,
      @Nullable TradeRouteResult result,
      @NotNull Instant currentUntil) {
    try {
      boolean ended =
          local.change(
              run -> {
                RouteRun last = run.ended(how, clock.instant(), result, currentUntil);
                store.save(last);
                return last;
              },
              true);
      if (ended) {
        announce(local);
        store.settle(local.id());
      }
    } finally {
      runs.remove(local.id());
    }
  }

  private void announce(@NotNull LocalRun local) {
    store.holders(local.id()).stream()
        .filter(JobHolder::web)
        .map(JobHolder::memberId)
        .distinct()
        .forEach(liveSync::jobsChanged);
  }

  @Override
  public void start() {
    lanes.reopen();
    beats =
        List.of(
            Beat.start("route-lease", this::renewLeases), Beat.start("route-report", this::report));
  }

  @Override
  public void stop() {
    beats.forEach(Beat::stop);
    beats = List.of();
    for (LocalRun local : runs.values()) {
      local.cancel();
      abort(local);
    }
    lanes.close();
  }

  @Override
  public boolean isRunning() {
    return !beats.isEmpty();
  }

  /**
   * What happens once a second on a thread of its own.
   *
   * @param thread the thread
   * @param task the repeated work
   */
  private record Beat(@NotNull ScheduledExecutorService thread, @NotNull ScheduledFuture<?> task) {

    @NotNull
    private static Beat start(@NotNull String name, @NotNull Runnable work) {
      ScheduledExecutorService thread =
          Executors.newSingleThreadScheduledExecutor(
              Thread.ofPlatform().daemon().name(name).factory());
      return new Beat(
          thread,
          thread.scheduleWithFixedDelay(
              work, BEAT.toMillis(), BEAT.toMillis(), TimeUnit.MILLISECONDS));
    }

    private void stop() {
      task.cancel(true);
      thread.shutdownNow();
    }
  }
}
