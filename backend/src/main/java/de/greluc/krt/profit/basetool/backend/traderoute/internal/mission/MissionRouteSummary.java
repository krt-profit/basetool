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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteStopTimes;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A mission route without its plan's stops (REQ-TRADE-112).
 *
 * @param id the route
 * @param name what the mission calls it
 * @param note the note every reader sees, or {@code null}
 * @param title its stop sequence
 * @param stops how many stops it has
 * @param profit the aUEC the plan earns
 * @param seconds how long the plan takes, or {@code null} when unknown
 * @param profitPerHour the plan's profit per hour, or {@code null} without a duration
 * @param cautiousProfit the plan's cautious profit in aUEC (REQ-TRADE-200)
 * @param cautiousProfitPerHour the plan's cautious profit per hour; {@code null} when unknown
 * @param snapshotAt when the plan was stored
 * @param stopTimes the stop times the route is computed with, a value for every kind
 * @param fleetSelected whether a fleet flies it; without one the ships of its source count
 * @param fleetChanged whether the fleet is no longer the one the plan was stored for
 * @param ships the ships of the plan
 * @param priceChangePercent the largest change of a price the plan uses from the share on that
 *     counts as a deviation, or {@code null} without one
 * @param labelVersion the counter of name and note
 * @param contentVersion the counter of plan, fleet and stop times
 * @param flown whether its fleet flies it at present (REQ-TRADE-136)
 * @param flies whether the caller may start its flight or, while it is flown, write it: as a member
 *     of the units that fly or a manager (REQ-TRADE-137)
 */
public record MissionRouteSummary(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable String note,
    @NotNull String title,
    int stops,
    @NotNull BigDecimal profit,
    @Nullable Double seconds,
    @Nullable BigDecimal profitPerHour,
    @NotNull BigDecimal cautiousProfit,
    @Nullable BigDecimal cautiousProfitPerHour,
    @NotNull Instant snapshotAt,
    @NotNull RouteStopTimes stopTimes,
    boolean fleetSelected,
    boolean fleetChanged,
    @NotNull @Unmodifiable List<MissionRouteShip> ships,
    @Nullable BigDecimal priceChangePercent,
    long labelVersion,
    long contentVersion,
    boolean flown,
    boolean flies) {

  /** Copies the ships. */
  public MissionRouteSummary {
    ships = List.copyOf(ships);
  }
}
