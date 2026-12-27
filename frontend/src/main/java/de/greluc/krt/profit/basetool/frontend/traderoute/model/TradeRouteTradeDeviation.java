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
import java.util.Set;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code TradeRouteTradeDeviation}: what became of one planned trade
 * of a stored route (REQ-TRADE-006, REQ-TRADE-085).
 *
 * @param commodityId the commodity
 * @param commodityName its name when the route was stored
 * @param side whether it was to be bought or sold
 * @param kinds the hard deviations, empty when only the price is another one
 * @param plannedScu how much all ships were to trade together in one run
 * @param remainingScu how much of the stock or demand one planned run may use, or {@code null} when
 *     unknown
 * @param price the expected price per SCU
 * @param lastPrice the last reported price per SCU
 * @param priceHighlighted whether one of the prices changed enough to be highlighted
 */
@DtoMirror
public record TradeRouteTradeDeviation(
    UUID commodityId,
    String commodityName,
    @BackendEnumAsString String side,
    Set<String> kinds,
    int plannedScu,
    Integer remainingScu,
    TradeRouteDifference price,
    TradeRouteDifference lastPrice,
    boolean priceHighlighted) {}
