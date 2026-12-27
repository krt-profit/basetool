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

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.RouteJobMetrics;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.RouteJobRefusal;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** The lanes of this replica (REQ-TRADE-042). */
@Component
class JobLanes {

  private static final int SHORT_SLOTS = 2;
  private static final int SHORT_SLOTS_OF_EXCHANGE = 1;
  private static final int LONG_SLOTS = 1;
  private static final int FAST_SLOTS = 2;
  private static final int FAST_SLOTS_OF_MEMBER = 2;

  /** An edit step takes a few seconds at most. */
  private static final Duration EDIT_STEP = Duration.ofSeconds(2);

  private final TradeRouteProperties.Jobs jobs;
  private final RouteJobMetrics metrics;
  private Map<LaneKind, JobLane> lanes;
  private boolean closed;

  /**
   * Opens the lanes.
   *
   * @param properties how many jobs may wait in each
   * @param metrics counts the jobs not taken on
   */
  JobLanes(@NotNull TradeRouteProperties properties, @NotNull RouteJobMetrics metrics) {
    jobs = properties.jobs();
    this.metrics = metrics;
    lanes = open(jobs);
  }

  @NotNull
  private static Map<LaneKind, JobLane> open(@NotNull TradeRouteProperties.Jobs jobs) {
    Map<LaneKind, JobLane> lanes = new EnumMap<>(LaneKind.class);
    lanes.put(
        LaneKind.SHORT_SEARCH,
        new JobLane(
            "route-search",
            new JobLane.Rules(
                SHORT_SLOTS,
                jobs.shortQueue(),
                SHORT_SLOTS_OF_EXCHANGE,
                false,
                true,
                Integer.MAX_VALUE)));
    lanes.put(
        LaneKind.LONG_SEARCH,
        new JobLane(
            "route-long-search",
            new JobLane.Rules(
                LONG_SLOTS, jobs.longQueue(), Integer.MAX_VALUE, true, true, Integer.MAX_VALUE)));
    lanes.put(
        LaneKind.FAST,
        new JobLane(
            "route-edit",
            new JobLane.Rules(
                FAST_SLOTS,
                jobs.fastQueue(),
                Integer.MAX_VALUE,
                false,
                false,
                FAST_SLOTS_OF_MEMBER)));
    return lanes;
  }

  /** Opens new lanes when they were closed, for a context that starts again. */
  synchronized void reopen() {
    if (closed) {
      lanes = open(jobs);
      closed = false;
    }
  }

  /**
   * Takes a job on.
   *
   * @param kind the lane
   * @param owner whose job it is
   * @return its place
   * @throws TradeRouteProblemException when the lane has no room, for this member or at all, or is
   *     closed
   */
  @NotNull
  synchronized JobLane.Place take(@NotNull LaneKind kind, @NotNull JobOwner owner) {
    return switch (Objects.requireNonNull(lanes.get(kind)).take(owner)) {
      case JobLane.Place place -> place;
      case JobLane.Refusal refusal -> {
        reasonOf(refusal, kind).ifPresent(metrics::refused);
        throw problemOf(refusal, kind);
      }
    };
  }

  /** What a refusal counts as; a replica that shuts down is no lack of room. */
  @NotNull
  private static Optional<RouteJobRefusal> reasonOf(
      @NotNull JobLane.Refusal refusal, @NotNull LaneKind kind) {
    return switch (refusal) {
      case MEMBER_LIMIT -> Optional.of(RouteJobRefusal.EDIT_LIMIT);
      case FULL -> Optional.of(kind.getWhenFull());
      case EXCHANGE_SHARE_USED -> Optional.of(RouteJobRefusal.EXCHANGE_SLOT_BUSY);
      case CLOSED -> Optional.empty();
    };
  }

  /** What the member is told about a refusal. */
  @NotNull
  private static TradeRouteProblemException problemOf(
      @NotNull JobLane.Refusal refusal, @NotNull LaneKind kind) {
    return switch (refusal) {
      case MEMBER_LIMIT ->
          TradeRouteProblemException.retryLater(
              TradeRouteProblemCode.TRADE_ROUTE_EDIT_LIMIT_REACHED,
              "error.traderoute.jobs.editLimit",
              EDIT_STEP);
      case FULL, EXCHANGE_SHARE_USED, CLOSED -> kind.refuse();
    };
  }

  /** Interrupts every job and drops the waiting ones. */
  synchronized void close() {
    closed = true;
    lanes.values().forEach(JobLane::close);
  }
}
