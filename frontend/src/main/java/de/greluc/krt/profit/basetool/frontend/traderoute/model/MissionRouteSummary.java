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
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code MissionRouteSummary}: a mission route in its list.
 *
 * @param id the route
 * @param name what the mission calls it
 * @param note the note every reader sees, or {@code null}
 * @param title its stop sequence
 * @param stops how many stops it has
 * @param profit the aUEC the plan earns
 * @param seconds how long the plan takes, or {@code null} when unknown
 * @param profitPerHour the plan's profit per hour, or {@code null} when unknown
 * @param cautiousProfit the plan's profit with the safety margin (REQ-TRADE-200)
 * @param cautiousProfitPerHour that profit per hour, or {@code null} when unknown
 * @param snapshotAt when the plan was stored
 * @param stopTimes the stop times of the route
 * @param fleetSelected whether a fleet flies it
 * @param fleetChanged whether the fleet is no longer the plan's
 * @param ships the ships of the plan
 * @param priceChangePercent the largest price change, or {@code null} without one
 * @param labelVersion the counter of name and note
 * @param contentVersion the counter of plan, fleet and stop times
 * @param flown whether its fleet flies it at present
 * @param flies whether the member may start its flight or join the one that runs
 */
@DtoMirror
public record MissionRouteSummary(
    UUID id,
    String name,
    String note,
    String title,
    int stops,
    BigDecimal profit,
    Double seconds,
    BigDecimal profitPerHour,
    BigDecimal cautiousProfit,
    BigDecimal cautiousProfitPerHour,
    Instant snapshotAt,
    RouteStopTimes stopTimes,
    boolean fleetSelected,
    boolean fleetChanged,
    List<MissionRouteShip> ships,
    BigDecimal priceChangePercent,
    long labelVersion,
    long contentVersion,
    boolean flown,
    boolean flies) {}
