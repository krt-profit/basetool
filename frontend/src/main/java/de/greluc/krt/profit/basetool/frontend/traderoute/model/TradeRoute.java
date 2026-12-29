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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code TradeRoute}: one route as every channel shows it. Stops are
 * named by their position, counted from zero in flying order; amounts are aUEC and durations
 * seconds.
 *
 * @param title its stops as one line of text (REQ-TRADE-079)
 * @param profit what all ships are expected to earn together
 * @param seconds the duration, or {@code null} with a leg of unknown time
 * @param profitPerHour the profit per hour, or {@code null} without a duration
 * @param capital the cash all ships need at the start together, at the cautious prices
 * @param revenue what all ships are expected to sell for
 * @param cautious what they earn with the safety margin
 * @param runsCovered how often today's stock and known demand cover the route, or {@code null}
 *     without data (REQ-TRADE-036)
 * @param oldestPriceAt when the oldest price it uses was reported, or {@code null} without cargo
 * @param estimated whether some value behind the duration is an estimate (REQ-TRADE-016)
 * @param roundTrip whether the last stop is the return to the first one
 * @param stops the stops, a round trip's return included
 * @param legs the leg to each stop after the first
 * @param lots which cargo is bought where and sold where
 * @param ships what each ship does, in the order of the request
 * @param marks what the member found sold out or unwanted
 * @param removedTerminalIds the terminals the member took off the route, which a search for better
 *     stops leaves out (REQ-TRADE-063)
 * @param missingForcedTerminalIds the forced terminals not on the route (REQ-TRADE-061)
 * @param change how the route differs from the one it was edited from, or {@code null} without one
 */
@DtoMirror
public record TradeRoute(
    String title,
    BigDecimal profit,
    Double seconds,
    BigDecimal profitPerHour,
    BigDecimal capital,
    BigDecimal revenue,
    CautiousEarnings cautious,
    Integer runsCovered,
    Instant oldestPriceAt,
    boolean estimated,
    boolean roundTrip,
    List<TradeRouteStop> stops,
    List<TradeRouteLeg> legs,
    List<TradeRouteLot> lots,
    List<TradeRouteShare> ships,
    List<RouteMark> marks,
    Set<UUID> removedTerminalIds,
    Set<UUID> missingForcedTerminalIds,
    TradeRouteChange change) {}
