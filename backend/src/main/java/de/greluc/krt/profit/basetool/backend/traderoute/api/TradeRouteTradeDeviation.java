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

import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What became of one planned trade of a stored route (REQ-TRADE-006, REQ-TRADE-085).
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
public record TradeRouteTradeDeviation(
    @NotNull UUID commodityId,
    @NotNull String commodityName,
    @NotNull TradeSide side,
    @NotNull @Unmodifiable Set<Kind> kinds,
    int plannedScu,
    @Nullable Integer remainingScu,
    @NotNull TradeRouteDifference price,
    @NotNull TradeRouteDifference lastPrice,
    boolean priceHighlighted) {

  /** Copies the set. */
  public TradeRouteTradeDeviation {
    kinds = Set.copyOf(kinds);
  }

  /** What keeps a trade from taking place as planned. */
  public enum Kind {
    /** The terminal has nothing to sell, or no longer sells the commodity. */
    SOLD_OUT,
    /** The terminal takes nothing more, or no longer buys the commodity. */
    NO_DEMAND,
    /** What is bought here can no longer be sold where it was to be. */
    NOT_SELLABLE,
    /** A commodity or offer filter of the route's own request keeps the trade out. */
    FILTERED_OUT,
    /** Stock or demand of one planned run no longer cover the planned amount. */
    AMOUNT_SHORT,
    /** The price is stale. */
    PRICE_STALE,
    /** The price is too old to plan with. */
    PRICE_EXPIRED
  }
}
