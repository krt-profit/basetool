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
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A computation as every replica sees it. It names nobody, so members with equal requests share it.
 *
 * @param id its id
 * @param status where it stands
 * @param startedAt when it began, or {@code null} while it waits
 * @param endedAt when it ended, or {@code null} before
 * @param currentUntil when the first price it may use changes its age band; from then on nobody may
 *     join it any more
 * @param ahead how many computations run or wait before it, 0 once it began
 * @param improvements how many better results it published while it ran
 * @param result what it found, the best so far while it runs; {@code null} before the first find
 */
public record RouteRun(
    @NotNull UUID id,
    @NotNull RouteJobStatus status,
    @Nullable Instant startedAt,
    @Nullable Instant endedAt,
    @NotNull Instant currentUntil,
    @With int ahead,
    int improvements,
    @Nullable TradeRouteResult result) {

  /** How long a finished result answers equal requests (REQ-TRADE-040). */
  static final Duration REUSED = Duration.ofMinutes(10);

  /**
   * Creates a computation that waits for its slot.
   *
   * @param currentUntil when the first price of its data changes its age band
   * @param ahead how many computations run or wait before it
   * @return the computation
   */
  @NotNull
  static RouteRun queued(@NotNull Instant currentUntil, int ahead) {
    return new RouteRun(
        UUID.randomUUID(), RouteJobStatus.QUEUED, null, null, currentUntil, ahead, 0, null);
  }

  @NotNull
  RouteRun started(@NotNull Instant now) {
    return new RouteRun(id, RouteJobStatus.RUNNING, now, null, currentUntil, 0, 0, null);
  }

  /**
   * Notes a better result while the computation goes on.
   *
   * @param found the best so far
   * @return the computation with it
   */
  @NotNull
  RouteRun improvedTo(@NotNull TradeRouteResult found) {
    return new RouteRun(
        id, status, startedAt, endedAt, currentUntil, ahead, improvements + 1, found);
  }

  /**
   * Ends the computation.
   *
   * @param how the last status
   * @param now when it ended
   * @param found the result, or {@code null} without one
   * @param until when the first price of the result changes its age band
   * @return the ended computation
   */
  @NotNull
  RouteRun ended(
      @NotNull RouteJobStatus how,
      @NotNull Instant now,
      @Nullable TradeRouteResult found,
      @NotNull Instant until) {
    return new RouteRun(id, how, startedAt, now, until, 0, improvements, found);
  }

  /**
   * Ends the computation without a result.
   *
   * @param now when
   * @return the aborted computation, which no equal request gets
   */
  @NotNull
  RouteRun aborted(@NotNull Instant now) {
    return ended(RouteJobStatus.ABORTED, now, null, Instant.MIN);
  }

  /**
   * Splits off what a member has who leaves the computation: the best so far, as a computation of
   * its own.
   *
   * @return the copy, in the same state
   */
  @NotNull
  RouteRun splitOff() {
    return new RouteRun(
        UUID.randomUUID(), status, startedAt, null, currentUntil, 0, improvements, result);
  }

  /**
   * Whether an equal request gets this computation instead of one of its own.
   *
   * @param now the time
   * @return {@code true} while it goes on or answered lately, and no price of it aged since
   */
  boolean answersEqualRequests(@NotNull Instant now) {
    boolean usable =
        switch (status) {
          case QUEUED, RUNNING -> true;
          case COMPLETED, DEADLINE -> now.isBefore(Objects.requireNonNull(endedAt).plus(REUSED));
          case STOPPED, DISCARDED, ABORTED -> false;
        };
    return usable && now.isBefore(currentUntil);
  }
}
