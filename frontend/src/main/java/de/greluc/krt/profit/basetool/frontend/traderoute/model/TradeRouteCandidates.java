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
 * Frontend mirror of the backend {@code TradeRouteCandidates}: the terminals for one more stop, the
 * best first under each key (REQ-TRADE-053, REQ-TRADE-054).
 *
 * @param now the figures of the base, or of the given stops when there is no base; {@code null} for
 *     a single stop, which is no route yet
 * @param upToHere the ranking by the route with the stop
 * @param withOnwardFlight the ranking that adds the best hop after it, or {@code null} where the
 *     next leg is part of the route already or no further stop fits
 * @param forced the forced terminals not on the route yet, with their values (REQ-TRADE-061)
 */
@DtoMirror
public record TradeRouteCandidates(
    TradeRouteFigures now,
    List<TradeRouteCandidate> upToHere,
    List<TradeRouteCandidate> withOnwardFlight,
    List<TradeRouteCandidate> forced) {}
