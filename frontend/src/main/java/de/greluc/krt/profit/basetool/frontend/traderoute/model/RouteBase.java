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

package de.greluc.krt.profit.basetool.frontend.traderoute.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code RouteBase}: the route an edit starts from, which is a job's
 * or the caller's running flight's (REQ-TRADE-050, REQ-TRADE-145).
 *
 * @param jobId a route job of the caller on the same channel that has ended and is still readable,
 *     or {@code null} for a flight
 * @param routeIndex the route's place in the job's result, counted from zero, or {@code null} for a
 *     flight
 * @param flightId the caller's running flight, or {@code null} for a job
 * @param routeCounter the counter of the flight's route the caller last saw, or {@code null} for a
 *     job
 */
@DtoMirror
public record RouteBase(UUID jobId, Integer routeIndex, UUID flightId, Long routeCounter) {

  /**
   * Names a route of a job.
   *
   * @param jobId the job
   * @param routeIndex the route's place in its result, counted from zero
   */
  public RouteBase(UUID jobId, int routeIndex) {
    this(jobId, routeIndex, null, null);
  }
}
