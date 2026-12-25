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
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Starts, reads and stops route jobs (REQ-TRADE-039 to REQ-TRADE-042). A job answers only to its
 * member through the channel that started it.
 */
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
    Started started = join(task, owner).orElseGet(() -> begin(task, owner));
    if (task.kind().isSearch()) {
      store
          .replaceSearch(started.ticket())
          .flatMap(older -> store.find(older, owner))
          .ifPresent(older -> leave(older, RouteJobStatus.DISCARDED));
    }
    store.keep(started.ticket(), properties.jobs().kept()).forEach(this::drop);
    return shown(started);
  }

  /** Takes a forgotten job off its computation and forgets one nobody holds any more. */
  private void drop(@NotNull JobTicket ticket) {
    UUID runId = ticket.runId();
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
   * Ends a job and keeps the best it found so far, also in its target. A job that ended stays as it
   * is.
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
        .flatMap(ticket -> store.find(ticket.runId()).map(run -> new Started(ticket, run)))
        .filter(found -> isReadable(found, clock.instant()))
        .orElseThrow(RouteJobs::expired);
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
    UUID runId = equal.get().id();
    JobTicket ticket = ticket(task, owner, equal.get());
    JobHolder holder = JobHolder.of(ticket);
    store.save(ticket, equal.get());
    store.hold(equal.get(), holder);
    Optional<RouteRun> held = reusable(task).filter(run -> run.id().equals(runId));
    if (held.isEmpty() || !settled(ticket, held.get())) {
      store.release(runId, holder);
      store.forget(ticket);
      return Optional.empty();
    }
    return Optional.of(new Started(ticket, held.get()));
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

  @NotNull
  private Started begin(@NotNull RouteTask task, @NotNull JobOwner owner) {
    JobLane.Place place = lanes.take(LaneKind.of(task.kind(), task.stops()), owner);
    try {
      RouteRun run = RouteRun.queued(task.currentUntil(), place.ahead());
      JobTicket ticket = ticket(task, owner, run);
      store.lease(run.id());
      store.save(run);
      store.save(ticket, run);
      store.hold(run, JobHolder.of(ticket));
      if (!store.claim(task.fingerprint(), run.id())) {
        Optional<Started> winner = join(task, owner);
        if (winner.isPresent()) {
          place.giveUp();
          store.forget(ticket);
          store.forget(run.id());
          return winner.get();
        }
        store.replace(task.fingerprint(), run.id());
      }
      runner.launch(place, run, ticket, task.work());
      return new Started(ticket, run);
    } catch (RuntimeException e) {
      place.giveUp();
      throw e;
    }
  }

  /**
   * Takes a job off its computation with the best found so far, unless it is over already.
   *
   * @param ticket the job
   * @param how why it leaves
   * @return the job as it stands then, or nothing when its computation has expired
   */
  @NotNull
  private Optional<Started> leave(@NotNull JobTicket ticket, @NotNull RouteJobStatus how) {
    runner.publish(ticket.runId());
    return store
        .find(ticket.runId())
        .map(run -> run.status().isEnded() ? new Started(ticket, run) : splitOff(ticket, run, how));
  }

  @NotNull
  private Started splitOff(
      @NotNull JobTicket ticket, @NotNull RouteRun run, @NotNull RouteJobStatus how) {
    RouteRun kept = run.leftBy(how, clock.instant()).withResult(written(ticket, run, how));
    JobTicket left = ticket.withRunId(kept.id());
    store.save(kept);
    store.save(left, kept);
    store.hold(kept, JobHolder.of(left));
    store.release(run.id(), JobHolder.of(ticket));
    runner.review(run.id());
    if (!ticket.owner().channel().isExchange()) {
      liveSync.jobsChanged(ticket.owner().memberId());
    }
    return new Started(left, kept);
  }

  /**
   * Writes what a stopped job shows to its target. The computation is left first, so that it writes
   * nothing more for this job.
   */
  @Nullable
  private TradeRouteResult written(
      @NotNull JobTicket ticket, @NotNull RouteRun run, @NotNull RouteJobStatus how) {
    TradeRouteResult found = run.result();
    if (ticket.target() == null) {
      return found;
    }
    store.release(run.id(), JobHolder.of(ticket));
    return found == null || how != RouteJobStatus.STOPPED
        ? found
        : writer.write(ticket, found, () -> true).orElseThrow();
  }

  @NotNull
  private JobTicket ticket(
      @NotNull RouteTask task, @NotNull JobOwner owner, @NotNull RouteRun run) {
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
        task.target());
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
