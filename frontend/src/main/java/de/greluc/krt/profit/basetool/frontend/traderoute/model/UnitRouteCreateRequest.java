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
 * Frontend mirror of the backend {@code UnitRouteCreateRequest}: adds a computed or a saved route
 * to a unit's list (REQ-TRADE-093).
 *
 * @param owningOrgUnitId the unit that keeps the route from then on
 * @param source the job and the route in it, or {@code null} for a saved route
 * @param savedRouteId a saved route of the member, or {@code null} for a computed one
 * @param name what the unit calls it
 * @param note the note the unit reads
 */
@DtoMirror
public record UnitRouteCreateRequest(
    UUID owningOrgUnitId, RouteBase source, UUID savedRouteId, String name, String note) {}
