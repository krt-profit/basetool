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
import java.util.List;
import java.util.Set;

/**
 * Frontend mirror of the backend {@code TradeRouteLeg}: the way from one stop to the next
 * (REQ-TRADE-030, REQ-TRADE-187).
 *
 * @param seconds the travel time of the slowest ship, or {@code null} when it is unknown
 * @param metres the flown distance, or {@code null} when it is unknown
 * @param gap why the way is unknown, or {@code null} when it is known
 * @param estimates why the leg is an estimate, empty when it is none
 * @param points the points it passes, both ends included; empty for an unknown way
 * @param sections the way between each two points
 * @param detour how it differs from the way without a closure, or {@code null} without one
 */
@DtoMirror
public record TradeRouteLeg(
    Double seconds,
    Double metres,
    @BackendEnumAsString String gap,
    Set<String> estimates,
    List<TradeRouteLegPoint> points,
    List<TradeRouteLegSection> sections,
    TradeRouteDetour detour) {}
