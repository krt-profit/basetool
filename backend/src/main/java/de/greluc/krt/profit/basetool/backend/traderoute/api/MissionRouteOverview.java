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

import java.math.BigDecimal;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A mission route as an overview of several missions shows it: its stored figures, without ships,
 * owners or cargo (REQ-TRADE-104).
 *
 * @param id the route
 * @param name what the mission calls it
 * @param title its stop sequence
 * @param ships how many ships fly it
 * @param profit the aUEC the plan earns
 * @param seconds how long the plan takes, or {@code null} when unknown
 * @param profitPerHour the plan's profit per hour, or {@code null} without a duration
 * @param cautiousProfit the plan's cautious profit in aUEC (REQ-TRADE-200)
 * @param cautiousProfitPerHour the plan's cautious profit per hour; {@code null} when unknown
 */
public record MissionRouteOverview(
    @NotNull UUID id,
    @NotNull String name,
    @NotNull String title,
    int ships,
    @NotNull BigDecimal profit,
    @Nullable Double seconds,
    @Nullable BigDecimal profitPerHour,
    @NotNull BigDecimal cautiousProfit,
    @Nullable BigDecimal cautiousProfitPerHour) {}
