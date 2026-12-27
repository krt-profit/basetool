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

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * The route something starts from (REQ-TRADE-050, REQ-TRADE-145): a route of a job, or the route of
 * the caller's running flight.
 *
 * @param jobId a route job of the caller on the same channel that has ended and is still readable,
 *     or {@code null} for a flight
 * @param routeIndex the route's place in the job's result, counted from zero, or {@code null} for a
 *     flight
 * @param flightId the caller's running flight, or {@code null} for a job
 * @param routeCounter the counter of the flight's route the caller last saw, or {@code null} for a
 *     job
 */
public record RouteBase(
    @Nullable UUID jobId,
    @Nullable @Min(0) Integer routeIndex,
    @Nullable UUID flightId,
    @Nullable @Min(0) Long routeCounter) {

  /**
   * Names a route of a job.
   *
   * @param jobId the job
   * @param routeIndex the route's place in its result, counted from zero
   */
  public RouteBase(@NotNull UUID jobId, int routeIndex) {
    this(jobId, routeIndex, null, null);
  }

  /**
   * Whether the route is a flight's.
   *
   * @return {@code false} for a route of a job
   */
  @JsonIgnore
  @Schema(hidden = true)
  public boolean isFlight() {
    return flightId != null;
  }

  /**
   * Whether exactly one route is named in full.
   *
   * @return {@code true} for a job with a route index or a flight with a route counter
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "A base names either a job and its route or a flight and its route counter")
  public boolean isOneRoute() {
    return isFlight()
        ? routeCounter != null && jobId == null && routeIndex == null
        : jobId != null && routeIndex != null && routeCounter == null;
  }
}
