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
 * Frontend mirror of the backend {@code TradeRouteShare}: what one ship of a route earns, in aUEC
 * (REQ-TRADE-038).
 *
 * @param shipTypeId its type
 * @param capital the cash it needs at the start, at the cautious prices
 * @param revenue what it is expected to sell for
 * @param profit what is expected to be left after its purchases
 * @param profitPerHour its profit per hour of the convoy, or {@code null} without a duration
 * @param cautious what it earns with the safety margin
 */
@DtoMirror
public record TradeRouteShare(
    UUID shipTypeId,
    BigDecimal capital,
    BigDecimal revenue,
    BigDecimal profit,
    BigDecimal profitPerHour,
    CautiousEarnings cautious) {}
