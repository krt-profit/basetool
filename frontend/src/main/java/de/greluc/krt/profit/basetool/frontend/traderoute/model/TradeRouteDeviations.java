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
 * Frontend mirror of the backend {@code TradeRouteDeviations}: what became of a stored route on
 * today's data (REQ-TRADE-085). New cargo lines are part of the route's {@code TradeRouteChange},
 * passed-over avoidances of the {@code RouteJob}.
 *
 * @param computable whether the stored stops still make a route; if not, the shown route is the
 *     stored one
 * @param profit the profit in aUEC
 * @param seconds the duration in seconds
 * @param profitPerHour the profit per hour in aUEC
 * @param stops the stops with a deviation, in flying order
 * @param ships the ships with a deviation, in the order of the request
 * @param changedDetours the positions of the legs whose detour is another one than before
 */
@DtoMirror
public record TradeRouteDeviations(
    boolean computable,
    TradeRouteDifference profit,
    TradeRouteDifference seconds,
    TradeRouteDifference profitPerHour,
    List<TradeRouteStopDeviation> stops,
    List<TradeRouteShipDeviation> ships,
    List<Integer> changedDetours) {}
