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
import java.util.List;

/**
 * Frontend mirror of the backend {@code MissionRoutesResponse}: the routes of a mission.
 *
 * @param routesVersion the counter of the order
 * @param limit how many routes a mission holds
 * @param manageable whether the member may change the routes
 * @param frozen whether the mission is over, which leaves the routes as they were planned and lets
 *     no flight start
 * @param units the units of the mission
 * @param routes the routes in their order
 * @param chains what each unit in a fleet flies in turn
 */
@DtoMirror
public record MissionRoutesResponse(
    long routesVersion,
    int limit,
    boolean manageable,
    boolean frozen,
    List<MissionFleetUnit> units,
    List<MissionRouteSummary> routes,
    List<RouteChain> chains) {}
