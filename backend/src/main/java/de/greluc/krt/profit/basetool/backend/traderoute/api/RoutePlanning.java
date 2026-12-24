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
