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
import java.util.List;

/**
 * Frontend mirror of the backend {@code TradeRouteFigures}: the key figures of a route.
 *
 * @param profit the expected profit in aUEC
 * @param seconds the duration, or {@code null} when it is unknown
 * @param profitPerHour the profit per hour, or {@code null} without a duration
 * @param profitPerShip the expected profit of each ship, in the order of the ships
 * @param cautiousProfitPerShip each ship's profit with the safety margin, in the same order
 * @param cautious what the route earns with the safety margin
 */
@DtoMirror
public record TradeRouteFigures(
    BigDecimal profit,
    Double seconds,
    BigDecimal profitPerHour,
    List<BigDecimal> profitPerShip,
    List<BigDecimal> cautiousProfitPerShip,
    CautiousEarnings cautious) {}
