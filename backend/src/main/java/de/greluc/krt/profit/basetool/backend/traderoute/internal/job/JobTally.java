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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobsUnavailableException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.RouteJobMetrics;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.RouteJobOutcome;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Counts every route job once (REQ-TRADE-178).
 *
 * <p>A job that an equal computation serves is counted at its start. The one that started a
 * computation is counted at its end, which its member's stop on one replica and the computation on
 * another can write at the same time: the first to claim the job counts it.
 *
 * <p>An end that cannot be claimed is not counted; counting never fails its caller.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class JobTally {

  private static final String COUNTED = "counted:";

  private final SharedStore store;
  private final RouteJobMetrics metrics;

  /**
   * Counts a job that an equal computation serves.
   *
   * @param ticket the job
   * @param run the computation
   */
  void served(@NotNull JobTicket ticket, @NotNull RouteRun run) {
    count(ticket, run.status().isEnded() ? RouteJobOutcome.CACHE_HIT : RouteJobOutcome.JOINED);
  }

  /**
   * Counts a job that is over, unless it is counted already.
   *
   * @param ticket the job
   * @param outcome how it ended
   */
  void ended(@NotNull JobTicket ticket, @NotNull RouteJobOutcome outcome) {
    ended(() -> List.of(ticket), outcome);
  }

  /**
   * Counts the jobs of a computation that is over, except those counted already.
   *
   * @param tickets reads the jobs
   * @param outcome how they ended
   */
  void ended(@NotNull Supplier<List<JobTicket>> tickets, @NotNull RouteJobOutcome outcome) {
    try {
      tickets.get().stream()
          .filter(ticket -> !ticket.joined() && claim(ticket, outcome))
          .forEach(ticket -> count(ticket, outcome));
    } catch (RouteJobsUnavailableException e) {
      log.warn("Could not count a route job as {}.", outcome, e);
    }
  }

  /**
   * Counts a job its member keeps no longer by what its computation shows, unless it is counted
   * already.
   *
   * @param ticket the job
   * @param run its computation
   */
  void forgotten(@NotNull JobTicket ticket, @NotNull RouteRun run) {
    ended(ticket, outcomeOf(run));
  }

  /**
   * Tells how a computation counts by the state it shows. An aborted one counts as lost.
   *
   * @param run the computation
   * @return the outcome of its jobs
   */
  @NotNull
  static RouteJobOutcome outcomeOf(@NotNull RouteRun run) {
    return switch (run.status()) {
      case QUEUED, RUNNING, DISCARDED -> RouteJobOutcome.DISCARDED;
      case STOPPED -> RouteJobOutcome.STOPPED;
      case DEADLINE -> RouteJobOutcome.DEADLINE;
      case ABORTED -> RouteJobOutcome.LEASE_EXPIRED;
      case COMPLETED ->
          Objects.requireNonNull(run.result()).refusal() == null
              ? RouteJobOutcome.COMPLETED
              : RouteJobOutcome.NOT_FITTING;
    };
  }

  private boolean claim(@NotNull JobTicket ticket, @NotNull RouteJobOutcome outcome) {
    return store.claim(COUNTED + ticket.id(), outcome.name(), RouteJobStore.UNFINISHED);
  }

  private void count(@NotNull JobTicket ticket, @NotNull RouteJobOutcome outcome) {
    metrics.ended(ticket.kind(), ticket.stops(), ticket.owner().channel(), outcome);
  }

  /**
   * Times a computation that was not cut short by a stop.
   *
   * @param starter the job that started it
   * @param duration how long it ran
   */
  void computed(@NotNull JobTicket starter, @NotNull Duration duration) {
    metrics.computed(starter.kind(), starter.stops(), duration);
  }
}
