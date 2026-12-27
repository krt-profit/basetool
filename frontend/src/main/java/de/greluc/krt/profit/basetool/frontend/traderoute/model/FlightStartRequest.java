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

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code FlightStartRequest}: starts a flight on a computed route.
 * The server takes the route from the job; a body that brings a plan of its own is refused
 * (REQ-TRADE-134).
 *
 * @param startId the id the page made for this start; a repeat names the same one
 * @param jobId a route job of the caller that has ended and is still readable
 * @param routeIndex the route's place in its result, counted from zero
 * @param sourceKind what the job was opened from; {@code COMPUTED} without a value
 * @param savedRouteId the caller's saved route behind the job, for {@code SAVED} only
 * @param unitRouteId the unit route behind the job, for {@code UNIT} only
 * @param replacesFlightId the running flight to abandon, or {@code null}
 */
@DtoMirror
public record FlightStartRequest(
    UUID startId,
    UUID jobId,
    Integer routeIndex,
    @BackendEnumAsString String sourceKind,
    UUID savedRouteId,
    UUID unitRouteId,
    UUID replacesFlightId) {}
