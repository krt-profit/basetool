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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a route job found. It holds no member data, so members with equal requests share it
 * (REQ-TRADE-040).
 *
 * @param dataVersion the data it was computed on
 * @param routes the routes, the best first; one for an edit, none for a list
 * @param candidates the terminals for a further stop, or {@code null} for any other job
 * @param alternatives what else a stop can load, or {@code null} for any other job
 */
public record TradeRouteResult(
    @NotNull String dataVersion,
    @NotNull @Unmodifiable List<TradeRoute> routes,
    @Nullable TradeRouteCandidates candidates,
    @Nullable @Unmodifiable List<TradeRouteAlternative> alternatives) {

  /** Copies the lists. */
  public TradeRouteResult {
    routes = List.copyOf(routes);
    alternatives = alternatives == null ? null : List.copyOf(alternatives);
  }
}
