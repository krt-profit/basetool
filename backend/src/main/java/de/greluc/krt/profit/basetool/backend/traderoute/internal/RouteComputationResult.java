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
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a search of a request found.
 *
 * @param dataVersion the data it was computed on (REQ-TRADE-043)
 * @param routes the best route and its alternatives, the best first
 * @param complete whether the search ran to its end
 * @param vanished what the request avoids and nobody knows any more, so that it has no effect
 *     (REQ-TRADE-029)
 */
public record RouteComputationResult(
    @NotNull String dataVersion,
    @NotNull @Unmodifiable List<ComputedRoute> routes,
    boolean complete,
    @NotNull RouteAvoidances vanished) {

  /** Copies the routes. */
  public RouteComputationResult {
    routes = List.copyOf(routes);
  }
}
