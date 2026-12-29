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

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A mission route with its stored plan, the briefing (REQ-TRADE-100).
 *
 * @param summary the route
 * @param plan the stored plan
 * @param maxStops the most stops its request asks for, or {@code null} for a fresh form's
 * @param frozen whether the mission is over, whose plan carries no ratings (REQ-TRADE-197)
 */
public record MissionRouteDetail(
    @NotNull MissionRouteSummary summary,
    @With @NotNull TradeRoute plan,
    @Nullable Integer maxStops,
    boolean frozen) {}
