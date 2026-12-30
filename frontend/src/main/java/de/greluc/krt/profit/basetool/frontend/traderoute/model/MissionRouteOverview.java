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
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code MissionRouteOverview}: the stored figures of a mission
 * route (REQ-TRADE-104).
 *
 * @param id the route
 * @param name what the mission calls it
 * @param title its stop sequence
 * @param ships how many ships fly it
 * @param profit the aUEC the plan earns
 * @param seconds how long the plan takes, or {@code null} when unknown
 * @param profitPerHour the plan's profit per hour, or {@code null} without a duration
 * @param cautiousProfit the plan's profit with the safety margin (REQ-TRADE-200)
 * @param cautiousProfitPerHour that profit per hour, or {@code null} when unknown
 */
@DtoMirror
public record MissionRouteOverview(
    UUID id,
    String name,
    String title,
    int ships,
    BigDecimal profit,
    Double seconds,
    BigDecimal profitPerHour,
    BigDecimal cautiousProfit,
    BigDecimal cautiousProfitPerHour) {}
