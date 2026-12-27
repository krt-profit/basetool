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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobsUnavailableException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.RouteJobOutcome;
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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.UnaryOperator;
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

  /** How long an unreachable store is left alone before the next attempt. */
  private static final Duration PAUSE = Duration.ofMillis(250);

  private final RouteJobStore store;
  private final JobLanes lanes;
  private final ResultWriter writer;
  private final TradeRouteLiveSync liveSync;
  private final TradeRouteProperties properties;
  private final Clock clock;
  private final JobTally tally;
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
   * @param starter the job that starts it
   * @param work what it computes
   */
  void launch(
      @NotNull JobLane.Place place,
      @NotNull RouteRun run,
      @NotNull JobTicket starter,
      @NotNull RouteWork work) {
    LocalRun local = new LocalRun(run, starter, work, place);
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
    if (local.publish(store::saveAlive)) {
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
      store.withdraw(local.getStarter().fingerprint(), local.id());
      if (store.holders(local.id()).isEmpty()) {
        local.abandon();
        runs.remove(local.id());
        store.forget(local.id());
      }
    }
  }

  /** Gives every computation's sign of life; nothing else may hold this up. */
  void renewLeases() {
    leases.round(
        runs.values(),
        local -> {
          if (!local.isLeaseLost() && !store.renewLease(local.id())) {
            local.loseLease();
          }
        });
  }

  /** Publishes what changed of every computation and ends those nobody waits for. */
  void report() {
    reports.round(
        runs.values(),
        local -> {
          if (local.isLeaseLost()) {
            giveUp(local);
          } else {
            publish(local);
            moveUp(local);
            review(local);
          }
        });
  }

  private void moveUp(@NotNull LocalRun local) {
    if (local.moveUp(store::saveAlive)) {
      announce(local);
    }
  }

  /** Lets the waiting members see that the computation counts as aborted. */
  private void giveUp(@NotNull LocalRun local) {
    if (!local.isOver()) {
      store.dropLease(local.id());
      announce(local);
      log.warn("Route computation {} lost its lease and ends.", local.id());
    }
    runs.remove(local.id());
  }

  private void execute(@NotNull LocalRun local) {
    try {
      if (begin(local)) {
        compute(local);
      }
    } catch (RuntimeException e) {
      log.error("Route computation {} cannot be stored.", local.id(), e);
      local.loseLease();
    }
  }

  private boolean begin(@NotNull LocalRun local) {
    AtomicBoolean begun = new AtomicBoolean();
    persist(
        local,
        () -> begun.set(local.change(run -> run.started(clock.instant()), store::saveAlive)));
    if (begun.get()) {
      insist(local, () -> announce(local));
    }
    return begun.get();
  }

  private void compute(@NotNull LocalRun local) {
    long start = System.nanoTime();
    long limit = properties.jobs().deadline().toNanos();
    RouteWork.Outcome outcome = null;
    try {
      outcome =
          local
              .getWork()
              .run(local::improve, () -> local.isCancelled() || System.nanoTime() - start >= limit);
      if (!isCutShort(local, outcome)) {
        tally.computed(local.getStarter(), Duration.ofNanos(System.nanoTime() - start));
        outcome = written(local, outcome);
      }
    } catch (RuntimeException e) {
      log.error("Route computation {} failed.", local.id(), e);
      outcome = null;
    } finally {
      finish(local, outcome);
    }
  }

  /** Writes what was found to the target of its job; without a job that waits it ends aborted. */
  private RouteWork.@Nullable Outcome written(
      @NotNull LocalRun local, RouteWork.@NotNull Outcome found) {
    return writer
        .write(local.getStarter(), found.result(), () -> isAwaited(local))
        .map(answer -> answer.equals(found.result()) ? found : found.answeredBy(answer))
        .orElse(null);
  }

  /**
   * Asks the store, since another replica may have ended the computation or taken its jobs off.
   * Every job that still waits is decided for this computation and leaves it no more.
   */
  private boolean isAwaited(@NotNull LocalRun local) {
    if (local.isCancelled() || !store.renewLease(local.id())) {
      return false;
    }
    store.beginWriting(local.id());
    return store.holders(local.id()).stream()
        .map(holder -> store.decide(holder.jobId(), local.id()))
        .toList()
        .contains(local.id());
  }

  private static boolean isCutShort(@NotNull LocalRun local, RouteWork.@Nullable Outcome outcome) {
    return local.isCancelled() && (outcome == null || !outcome.complete());
  }

  /** Stores the end; what cut a cancelled computation short takes care of its end itself. */
  private void finish(@NotNull LocalRun local, RouteWork.@Nullable Outcome outcome) {
    if (isCutShort(local, outcome)) {
      return;
    }
    UnaryOperator<RouteRun> end =
        outcome == null ? run -> run.aborted(clock.instant()) : run -> ended(run, outcome);
    AtomicBoolean effective = new AtomicBoolean();
    persist(local, () -> effective.set(end(local, end)));
    if (effective.get()) {
      tally.ended(() -> store.ticketsOf(local.id()), counted(outcome));
      insist(local, () -> tellEnd(local));
      runs.remove(local.id());
    }
  }

  @NotNull
  private static RouteJobOutcome counted(RouteWork.@Nullable Outcome outcome) {
    if (outcome == null) {
      return RouteJobOutcome.FAILED;
    }
    if (!outcome.complete()) {
      return RouteJobOutcome.DEADLINE;
    }
    return outcome.result().refusal() == null
        ? RouteJobOutcome.COMPLETED
        : RouteJobOutcome.NOT_FITTING;
  }

  /** Stores the end and tells whether this replica's end is the one that took effect. */
  private boolean end(@NotNull LocalRun local, @NotNull UnaryOperator<RouteRun> end) {
    return local.end(end, run -> store.saveEnd(run, local.getStarter().id()));
  }

  @NotNull
  private RouteRun ended(@NotNull RouteRun run, RouteWork.@NotNull Outcome outcome) {
    return run.ended(
        outcome.complete() ? RouteJobStatus.COMPLETED : RouteJobStatus.DEADLINE,
        clock.instant(),
        outcome.result(),
        outcome.currentUntil());
  }

  private void tellEnd(@NotNull LocalRun local) {
    announce(local);
    store.settle(local.id());
  }

  /** Stores a state; a computation whose state cannot be stored in time counts as aborted. */
  private void persist(@NotNull LocalRun local, @NotNull Runnable step) {
    if (!insist(local, step) && !local.isCancelled()) {
      local.loseLease();
    }
  }

  /**
   * Repeats a step while the store is unreachable, for as long as a lease lives and the computation
   * is not cancelled.
   *
   * @param local the computation
   * @param step what is done; repeating it does no harm
   * @return whether it was done
   */
  private boolean insist(@NotNull LocalRun local, @NotNull Runnable step) {
    Instant until = clock.instant().plus(RouteJobStore.LEASE);
    while (true) {
      try {
        step.run();
        return true;
      } catch (RouteJobsUnavailableException e) {
        if (local.isCancelled() || !clock.instant().isBefore(until) || !pause()) {
          log.warn("Could not store the state of route computation {}.", local.id(), e);
          return false;
        }
      }
    }
  }

  /** Waits before the next attempt; an interrupted thread waits no more. */
  private static boolean pause() {
    try {
      Thread.sleep(PAUSE);
      return true;
    } catch (InterruptedException _) {
      Thread.currentThread().interrupt();
      return false;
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
    runs.values().forEach(LocalRun::cancel);
    abortAll();
    lanes.close();
    runs.clear();
  }

  /** Stores the ends until the store is unreachable; the leases of the others run out. */
  private void abortAll() {
    try {
      for (LocalRun local : runs.values()) {
        if (end(local, run -> run.aborted(clock.instant()))) {
          tally.ended(() -> store.ticketsOf(local.id()), JobTally.outcomeOf(local.last()));
          tellEnd(local);
        }
      }
    } catch (RouteJobsUnavailableException e) {
      log.warn("Could not store the end of every route computation.", e);
    }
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
