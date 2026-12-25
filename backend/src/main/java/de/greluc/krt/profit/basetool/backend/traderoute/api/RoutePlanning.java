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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Route jobs for the other channels of the application (REQ-TRADE-039): the web's searches under
 * the web's validation, budget and lanes, owned by a member and a channel.
 */
public interface RoutePlanning {

  /**
   * Starts a search for the best routes.
   *
   * @param memberId the member the job belongs to
   * @param channel the channel the job belongs to
   * @param request what is searched for
   * @return the job, waiting, running or answered
   * @throws jakarta.validation.ConstraintViolationException when the request is malformed
   * @throws TradeRouteProblemException when the request cannot be answered or no job is taken on
   */
  @NotNull
  RouteJob search(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull @Valid RouteRequest request);

  /**
   * Computes a saved route of the member anew on its stops (REQ-TRADE-084). With its own ships its
   * snapshot is replaced once the computation ran to its end; with others nothing of it changes but
   * the time it was opened last.
   *
   * @param memberId the member the route and the job belong to
   * @param channel the channel the job belongs to
   * @param routeId the saved route
   * @param ships the ships to count with, empty for the route's own
   * @param admission what the route may be opened as; a refused one starts no job and does not
   *     count as opened
   * @return the job, whose result names the deviations from the snapshot
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the member has no
   *     such route
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the content is not
   *     the admitted one any more
   * @throws jakarta.validation.ConstraintViolationException when the ships are malformed
   * @throws TradeRouteProblemException when a ship is unknown or no job is taken on
   */
  @NotNull
  RouteJob openSaved(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID routeId,
      @NotNull List<RouteShipEntry> ships,
      @NotNull RouteAdmission admission);

  /**
   * Computes a shared route anew on its stops and stores nothing (REQ-TRADE-091).
   *
   * @param memberId the member the job belongs to
   * @param channel the channel the job belongs to
   * @param code the share code as typed; every call costs one lookup of the member's budget
   * @param ships the ships to count with, empty for the shared ones
   * @return the job, whose result names the deviations from the shared snapshot
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the code opens no
   *     route
   * @throws de.greluc.krt.profit.basetool.backend.kernel.RateLimitExceededException when the
   *     member's lookups are used up
   * @throws jakarta.validation.ConstraintViolationException when the ships are malformed
   * @throws TradeRouteProblemException when a ship is unknown or no job is taken on
   */
  @NotNull
  RouteJob openShared(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull String code,
      @NotNull List<RouteShipEntry> ships);

  /**
   * Reads what the route of a job was computed for.
   *
   * @param memberId the member the job belongs to
   * @param channel the channel the job belongs to
   * @param base the route
   * @return its working request
   * @throws TradeRouteProblemException when the job is unknown, expired or of another member or
   *     channel, or holds no such route
   */
  @NotNull
  RouteRequest requestOf(
      @NotNull UUID memberId, @NotNull RouteJobChannel channel, @NotNull @Valid RouteBase base);

  /**
   * Plans the cargo of given stops (REQ-TRADE-044, block 1).
   *
   * @param memberId the member the base and the job belong to
   * @param channel the channel the base and the job belong to
   * @param request the step
   * @return the job
   * @throws jakarta.validation.ConstraintViolationException when the step is malformed
   * @throws TradeRouteProblemException when the base, the stops or anything else does not fit, or
   *     no job is taken on
   */
  @NotNull
  RouteJob replan(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull @Valid RouteReplanRequest request);

  /**
   * Searches better stops around the pinned ones (REQ-TRADE-044, block 2).
   *
   * @param memberId the member the base and the job belong to
   * @param channel the channel the base and the job belong to
   * @param request the step
   * @return the job
   * @throws jakarta.validation.ConstraintViolationException when the step is malformed
   * @throws TradeRouteProblemException when the base, the stops or anything else does not fit, or
   *     no job is taken on
   */
  @NotNull
  RouteJob optimise(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull @Valid RouteOptimiseRequest request);

  /**
   * Ranks the terminals for one more stop (REQ-TRADE-044, block 3).
   *
   * @param memberId the member the base and the job belong to
   * @param channel the channel the base and the job belong to
   * @param request the step
   * @return the job
   * @throws jakarta.validation.ConstraintViolationException when the step is malformed
   * @throws TradeRouteProblemException when the base, the stops or anything else does not fit, or
   *     no job is taken on
   */
  @NotNull
  RouteJob candidates(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull @Valid RouteCandidatesRequest request);

  /**
   * Lists what else a stop can load (REQ-TRADE-044, block 4).
   *
   * @param memberId the member the base and the job belong to
   * @param channel the channel the base and the job belong to
   * @param request the step
   * @return the job
   * @throws jakarta.validation.ConstraintViolationException when the step is malformed
   * @throws TradeRouteProblemException when the base, the stops or anything else does not fit, or
   *     no job is taken on
   */
  @NotNull
  RouteJob alternatives(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull @Valid RouteAlternativesRequest request);

  /**
   * Reads a job.
   *
   * @param memberId the member the job belongs to
   * @param channel the channel the job belongs to
   * @param jobId the job
   * @return the job as it stands
   * @throws TradeRouteProblemException when it is unknown, expired or of another member or channel
   */
  @NotNull
  RouteJob read(@NotNull UUID memberId, @NotNull RouteJobChannel channel, @NotNull UUID jobId);

  /**
   * Stops a job, which keeps the best route it found.
   *
   * @param memberId the member the job belongs to
   * @param channel the channel the job belongs to
   * @param jobId the job
   * @return the job as it stands
   * @throws TradeRouteProblemException when it is unknown, expired or of another member or channel
   */
  @NotNull
  RouteJob stop(@NotNull UUID memberId, @NotNull RouteJobChannel channel, @NotNull UUID jobId);
}
