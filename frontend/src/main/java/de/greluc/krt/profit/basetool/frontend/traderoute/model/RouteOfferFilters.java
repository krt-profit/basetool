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

/**
 * Frontend mirror of the backend {@code RouteOfferFilters}: how good the data and ratings of an
 * offer must be (REQ-TRADE-026, REQ-TRADE-128).
 *
 * @param probablyAvailableOnly whether only probably available price rows count
 * @param maxDanger the highest mean danger of a place in half steps, or {@code null} for no limit
 * @param maxBugs the highest mean bug rating of a terminal in half steps, or {@code null} for no
 *     limit
 * @param minAvailabilityPercent the lowest availability of a commodity at a terminal in steps of
 *     ten percent, or {@code null} for no limit
 */
@DtoMirror
public record RouteOfferFilters(
    boolean probablyAvailableOnly,
    BigDecimal maxDanger,
    BigDecimal maxBugs,
    Integer minAvailabilityPercent) {}
