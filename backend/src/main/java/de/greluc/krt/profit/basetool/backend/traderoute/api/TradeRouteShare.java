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
 * What one ship of a route earns, in aUEC (REQ-TRADE-038).
 *
 * @param shipTypeId its type
 * @param capital the cash it needs at the start, at the cautious prices
 * @param revenue what it is expected to sell for
 * @param profit what is expected to be left after its purchases
 * @param profitPerHour its profit per hour of the convoy, or {@code null} without a duration
 * @param cautious what it earns with the safety margin, as expected when a stored route lacks it
 */
public record TradeRouteShare(
    @NotNull UUID shipTypeId,
    @NotNull BigDecimal capital,
    @NotNull BigDecimal revenue,
    @NotNull BigDecimal profit,
    @Nullable BigDecimal profitPerHour,
    CautiousEarnings cautious) {

  /** Fills in the cautious earnings a stored route lacks. */
  public TradeRouteShare {
    cautious = cautious == null ? new CautiousEarnings(profit, revenue, profitPerHour) : cautious;
  }
}
