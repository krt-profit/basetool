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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteAvoidances;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import org.jetbrains.annotations.NotNull;

/**
 * A request the current data can answer.
 *
 * @param query what the engine searches
 * @param data the data version the request was checked against and is computed on
 * @param snapshot that data with its prices judged at the time of the request
 * @param travel under which conditions the legs between its stops are computed
 * @param vanished what the request avoids and nobody knows any more, so that it has no effect
 */
public record ResolvedRequest(
    @NotNull RouteQuery query,
    @NotNull RouteData data,
    @NotNull RouteSnapshot snapshot,
    @NotNull TravelConditions travel,
    @NotNull RouteAvoidances vanished) {}
