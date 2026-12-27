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
 * The terminals for one more stop, the best first under each key (REQ-TRADE-053, REQ-TRADE-054).
 *
 * @param now the figures of the base, or of the given stops when there is no base; {@code null} for
 *     a single stop, which is no route yet
 * @param upToHere the ranking by the route with the stop
 * @param withOnwardFlight the ranking that adds the best hop after it, or {@code null} where the
 *     next leg is part of the route already or no further stop fits
 * @param forced the forced terminals not on the route yet, with their values (REQ-TRADE-061)
 */
public record TradeRouteCandidates(
    @Nullable TradeRouteFigures now,
    @NotNull @Unmodifiable List<TradeRouteCandidate> upToHere,
    @Nullable @Unmodifiable List<TradeRouteCandidate> withOnwardFlight,
    @NotNull @Unmodifiable List<TradeRouteCandidate> forced) {

  /** Copies the lists. */
  public TradeRouteCandidates {
    upToHere = List.copyOf(upToHere);
    withOnwardFlight = withOnwardFlight == null ? null : List.copyOf(withOnwardFlight);
    forced = List.copyOf(forced);
  }
}
