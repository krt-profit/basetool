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

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import de.greluc.krt.profit.basetool.frontend.starmap.model.RouteAvoidances;
import de.greluc.krt.profit.basetool.technical.ExactIntegerDeserializer;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * Frontend mirror of the backend {@code RouteRequest}: a request for a trade route (REQ-TRADE-017,
 * REQ-TRADE-020 to REQ-TRADE-026). Only the ship list is required; every other value left out is a
 * fresh form's (REQ-TRADE-027).
 *
 * @param ships the ships that fly, one to ten in all
 * @param maxStops the most stops of the route, or {@code null} for a fresh form's
 * @param roundTrip whether the route ends at its first stop
 * @param startTerminalId the first stop, or {@code null} for the engine's choice
 * @param endTerminalId the last stop, or {@code null} for the engine's choice
 * @param objective what the search optimises; left out it is profit per hour, or maximum profit
 *     while a ship has no known drive
 * @param timeLimitMinutes the longest duration, only for maximum profit
 * @param minimumProfit the least profit in aUEC, only for fastest and required there
 * @param places where stops may lie
 * @param forcedTerminalIds the terminals that must be stops, whatever the place filters
 * @param excludedTerminalIds the terminals that are never stops, whatever the other settings
 * @param commodities which commodities may be traded
 * @param offers how good data and ratings must be
 * @param avoided the jump connections and star systems the route must not take
 * @param plannedRuns how often the route is to be flown on today's stock, once when left out
 * @param safetyMarginPercent how much dearer a purchase and cheaper a sale is planned, or {@code
 *     null} for a fresh form's (REQ-TRADE-200)
 * @param stopTimes the stop times to compute with, or {@code null} for the member's own
 */
@DtoMirror
public record RouteRequest(
    List<RouteShipEntry> ships,
    Integer maxStops,
    boolean roundTrip,
    UUID startTerminalId,
    UUID endTerminalId,
    @BackendEnumAsString String objective,
    Integer timeLimitMinutes,
    Long minimumProfit,
    RoutePlaceFilters places,
    Set<UUID> forcedTerminalIds,
    Set<UUID> excludedTerminalIds,
    RouteCommodityFilters commodities,
    RouteOfferFilters offers,
    RouteAvoidances avoided,
    Integer plannedRuns,
    @JsonDeserialize(using = ExactIntegerDeserializer.class) Integer safetyMarginPercent,
    RouteStopTimes stopTimes) {}
