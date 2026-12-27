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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobsUnavailableException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.RouteJobOutcome;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;

/**
 * Starts, reads and stops route jobs (REQ-TRADE-039 to REQ-TRADE-042). A job answers only to its
 * member through the channel that started it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RouteJobs {

  private final RouteJobStore store;
  private final JobLanes lanes;
  private final RouteRunner runner;
  private final ResultWriter writer;
  private final TradeRouteLiveSync liveSync;
  private final TradeRouteProperties properties;
  private final Clock clock;
  private final JobTally tally;

  /**
   * Starts a job. An equal request that runs or answered lately serves it; a search replaces the
   * older one of its member and channel.
   *
   * @param task the checked request
   * @param owner who asks
   * @return the job
   * @throws TradeRouteProblemException when the lane of the job has no room
   */
  @NotNull
  public RouteJob start(@NotNull RouteTask task, @NotNull JobOwner owner) {
    return shown(join(task, owner).orElseGet(() -> begin(task, owner)));
  }

  /**
   * Makes a job the one search of its member and channel and one of those its member keeps. The
   * older search leaves before the new one takes its name, so that a start the store interrupts
   * hides it from no later one.
   */
  private void enrol(@NotNull JobTicket ticket) {
    if (ticket.kind().isSearch()) {
      JobOwner owner = ticket.owner();
      Optional<UUID> older = store.searchOf(owner);
      older.ifPresent(search -> discard(search, owner));
      store
          .replaceSearch(ticket)
          .filter(replaced -> !older.equals(Optional.of(replaced)))
          .ifPresent(search -> discard(search, owner));
    }
    keep(ticket);
  }

  private void keep(@NotNull JobTicket ticket) {
    store.keep(ticket, properties.jobs().kept()).forEach(this::drop);
  }

  /** Whether a newer search of its member and channel took a job's place. */
  private boolean isOvertaken(@NotNull JobTicket ticket) {
    return ticket.kind().isSearch()
        && !store.searchOf(ticket.owner()).equals(Optional.of(ticket.id()));
  }

  private void discard(@NotNull UUID searchId, @NotNull JobOwner owner) {
    store.find(searchId, owner).ifPresent(older -> leave(older, RouteJobStatus.DISCARDED));
  }

  /** Takes a forgotten job off its computation and forgets one nobody holds any more. */
  private void drop(@NotNull JobTicket ticket) {
    UUID runId = store.currentRunOf(ticket);
    if (store.find(runId).filter(run -> !run.status().isEnded()).isPresent()) {
      tally.ended(ticket, RouteJobOutcome.DISCARDED);
    }
    store.release(runId, JobHolder.of(ticket));
    runner.review(runId);
    if (isUnheldAndEnded(runId)) {
      store.withdraw(ticket.fingerprint(), runId);
      if (isUnheldAndEnded(runId)) {
        store.forget(runId);
      }
    }
  }

  private boolean isUnheldAndEnded(@NotNull UUID runId) {
    return store.holders(runId).isEmpty()
        && store.find(runId).filter(run -> run.status().isEnded()).isPresent();
  }

  /**
   * Reads a job.
   *
   * @param jobId the job
   * @param owner who asks
   * @return the job
   * @throws TradeRouteProblemException with {@code TRADE_ROUTE_JOB_EXPIRED} when it is unknown,
   *     expired or another's
   */
  @NotNull
  public RouteJob read(@NotNull UUID jobId, @NotNull JobOwner owner) {
    return shown(find(jobId, owner));
  }

  /**
   * Ends a job and keeps the best it found so far, also in its target. A job that ended, that was
   * stopped already or whose result is being written stays as it is.
   *
   * @param jobId the job
   * @param owner who asks
   * @return the job
   * @throws TradeRouteProblemException with {@code TRADE_ROUTE_JOB_EXPIRED} when it is unknown,
   *     expired or another's
   */
  @NotNull
  public RouteJob stop(@NotNull UUID jobId, @NotNull JobOwner owner) {
    return leave(find(jobId, owner).ticket(), RouteJobStatus.STOPPED)
        .map(this::shown)
        .orElseThrow(RouteJobs::expired);
  }

  @NotNull
  private Started find(@NotNull UUID jobId, @NotNull JobOwner owner) {
    return store
        .find(jobId, owner)
        .flatMap(ticket -> currentRunOf(ticket).map(run -> new Started(ticket, run)))
        .filter(found -> isReadable(found, clock.instant()))
        .orElseThrow(RouteJobs::expired);
  }

  /** Asks twice, since the job may get its own computation just before the old one is forgotten. */
  @NotNull
  private Optional<RouteRun> currentRunOf(@NotNull JobTicket ticket) {
    return store.find(store.currentRunOf(ticket)).or(() -> store.find(store.currentRunOf(ticket)));
  }

  @NotNull
  private static TradeRouteProblemException expired() {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_JOB_EXPIRED, "error.traderoute.jobs.expired");
  }

  private static boolean isReadable(@NotNull Started found, @NotNull Instant now) {
    Instant ended = found.run().endedAt();
    if (ended == null) {
      return true;
    }
    Instant created = found.ticket().createdAt();
    Instant last = created.isAfter(ended) ? created : ended;
    return now.isBefore(last.plus(RouteJobStore.READABLE));
  }

  /** Lets a job take part in an equal computation, if there is one it can still rely on. */
  @NotNull
  private Optional<Started> join(@NotNull RouteTask task, @NotNull JobOwner owner) {
    Optional<RouteRun> equal = reusable(task);
    if (equal.isEmpty()) {
      return Optional.empty();
    }
    RouteRun run = equal.get();
    JobTicket ticket = ticket(task, owner, run, true);
    JobHolder holder = JobHolder.of(ticket);
    try {
      store.save(ticket, run);
      store.hold(run, holder);
      Optional<RouteRun> held = reusable(task).filter(now -> now.id().equals(run.id()));
      if (held.isEmpty() || !settled(ticket, held.get())) {
        store.release(run.id(), holder);
        store.forget(ticket);
        return Optional.empty();
      }
      enrol(ticket);
      tally.served(ticket, held.get());
      return Optional.of(new Started(ticket, held.get()));
    } catch (RuntimeException e) {
      takeBack(e, () -> store.release(run.id(), holder));
      takeBack(e, () -> store.forget(ticket));
      throw e;
    }
  }

  /** Undoes a step of a failed start, as far as the store answers. */
  private static void takeBack(@NotNull RuntimeException failure, @NotNull Runnable step) {
    try {
      step.run();
    } catch (RouteJobsUnavailableException e) {
      failure.addSuppressed(e);
    }
  }

  @NotNull
  private Optional<RouteRun> reusable(@NotNull RouteTask task) {
    return store
        .runOf(task.fingerprint())
        .flatMap(store::find)
        .filter(run -> run.answersEqualRequests(clock.instant()));
  }

  /** Gives a job of a computation that ended meanwhile the readable time. */
  private boolean settled(@NotNull JobTicket ticket, @NotNull RouteRun run) {
    if (!run.status().isEnded()) {
      return true;
    }
    store.save(ticket, run);
    store.hold(run, JobHolder.of(ticket));
    return store.keepReadable(run.id());
  }

  /**
   * Starts a computation of its own. Everything the start stores is stored before the computation
   * begins, so that a start the store interrupts leaves nothing that computes or writes.
   */
  @NotNull
  private Started begin(@NotNull RouteTask task, @NotNull JobOwner owner) {
    JobLane.Place place = lanes.take(LaneKind.of(task.kind(), task.stops()), owner);
    RouteRun run = RouteRun.queued(task.currentUntil(), place.ahead());
    JobTicket ticket = ticket(task, owner, run, false);
    try {
      store.lease(run.id());
      store.save(run);
      store.save(ticket, run);
      store.hold(run, JobHolder.of(ticket));
      enrol(ticket);
      if (!store.claim(task.fingerprint(), run.id())) {
        store.forget(ticket);
        Optional<Started> winner = join(task, owner);
        if (winner.isPresent()) {
          place.giveUp();
          forgetUnused(run.id());
          return winner.get();
        }
        store.save(ticket, run);
        keep(ticket);
        if (isOvertaken(ticket)) {
          final Started left =
              leave(ticket, RouteJobStatus.DISCARDED).orElseThrow(RouteJobs::expired);
          place.giveUp();
          forgetUnused(run.id());
          return left;
        }
        store.replace(task.fingerprint(), run.id());
      }
      runner.launch(place, run, ticket, task.work());
      return new Started(ticket, run);
    } catch (RuntimeException e) {
      place.giveUp();
      takeBack(e, () -> store.withdraw(task.fingerprint(), run.id()));
      takeBack(e, () -> store.forget(ticket));
      takeBack(e, () -> store.forget(run.id()));
      throw e;
    }
  }

  /** Forgets a computation that never began; one the store keeps expires by itself. */
  private void forgetUnused(@NotNull UUID runId) {
    try {
      store.forget(runId);
    } catch (RouteJobsUnavailableException e) {
      log.warn("The unused route computation {} stays until it expires.", runId, e);
    }
  }

  /**
   * Takes a job off its computation with the best found so far, unless it is over already, writes
   * its result, or another call took the job off.
   *
   * @param ticket the job
   * @param how why it leaves
   * @return the job as it stands then, or nothing when its computation has expired
   */
  @NotNull
  private Optional<Started> leave(@NotNull JobTicket ticket, @NotNull RouteJobStatus how) {
    runner.publish(ticket.runId());
    return currentRunOf(ticket)
        .flatMap(run ->
            isLeavable(ticket, run)
                ? splitOff(ticket, run, how)
                : Optional.of(new Started(ticket, run)));
  }

  private boolean isLeavable(@NotNull JobTicket ticket, @NotNull RouteRun run) {
    return run.id().equals(ticket.runId()) && !run.status().isEnded() && !store.isWriting(run.id());
  }

  /**
   * Gives a job a computation of its own. It is there with its holder before it is decided, and the
   * old holder goes afterwards, so that a reader finds the job at every moment.
   */
  @NotNull
  private Optional<Started> splitOff(
      @NotNull JobTicket ticket, @NotNull RouteRun run, @NotNull RouteJobStatus how) {
    RouteRun own = run.splitOff();
    TradeRouteResult found = own.result();
    boolean writes = ticket.target() != null && how == RouteJobStatus.STOPPED && found != null;
    RouteRun kept = writes ? own : own.ended(how, clock.instant(), found, own.currentUntil());
    if (writes) {
      store.lease(kept.id());
    }
    store.save(kept);
    store.hold(kept, JobHolder.of(ticket));
    UUID decided = store.decide(ticket.id(), kept.id());
    if (!decided.equals(kept.id())) {
      store.forget(kept.id());
      return store.find(decided).map(other -> new Started(ticket, other));
    }
    store.release(run.id(), JobHolder.of(ticket));
    runner.review(run.id());
    RouteRun last = writes ? written(ticket, kept, Objects.requireNonNull(found)) : kept;
    tally.ended(ticket, counted(last.status()));
    store.save(ticket, last);
    if (!ticket.owner().channel().isExchange()) {
      liveSync.jobsChanged(ticket.owner().memberId());
    }
    return Optional.of(new Started(ticket, last));
  }

  /** A stopped job whose result could not be written ends aborted. */
  @NotNull
  private static RouteJobOutcome counted(@NotNull RouteJobStatus left) {
    return switch (left) {
      case STOPPED -> RouteJobOutcome.STOPPED;
      case DISCARDED -> RouteJobOutcome.DISCARDED;
      case QUEUED, RUNNING, COMPLETED, DEADLINE, ABORTED -> RouteJobOutcome.FAILED;
    };
  }

  /**
   * Writes what a stopped job shows to its target and stores the end. Without a sign of life in
   * time the job counts as aborted, and then nothing is written any more.
   */
  @NotNull
  private RouteRun written(
      @NotNull JobTicket ticket, @NotNull RouteRun kept, @NotNull TradeRouteResult found) {
    RouteRun end;
    try {
      end =
          writer
              .write(ticket, found, () -> store.renewLease(kept.id()))
              .map(answer ->
                  kept.ended(RouteJobStatus.STOPPED, clock.instant(), answer, Instant.MIN))
              .orElseGet(() -> kept.aborted(clock.instant()));
    } catch (RuntimeException e) {
      log.error("What the stopped route job {} found could not be written.", ticket.id(), e);
      end = kept.aborted(clock.instant());
    }
    boolean effective = store.saveEnd(end, ticket.id());
    store.settle(kept.id());
    return effective ? end : store.find(kept.id()).orElseGet(() -> kept.aborted(clock.instant()));
  }

  @NotNull
  private JobTicket ticket(
      @NotNull RouteTask task, @NotNull JobOwner owner, @NotNull RouteRun run, boolean joined) {
    return new JobTicket(
        UUID.randomUUID(),
        owner,
        task.kind(),
        task.stops(),
        clock.instant(),
        run.id(),
        task.fingerprint(),
        task.request(),
        task.ships(),
        task.vanished(),
        task.target(),
        task.basedOn(),
        joined);
  }

  @NotNull
  private RouteJob shown(@NotNull Started job) {
    return job.ticket().with(job.run(), properties.jobs().deadline());
  }

  /**
   * A job with its computation.
   *
   * @param ticket the job
   * @param run the computation
   */
  private record Started(@NotNull JobTicket ticket, @NotNull RouteRun run) {}
}
