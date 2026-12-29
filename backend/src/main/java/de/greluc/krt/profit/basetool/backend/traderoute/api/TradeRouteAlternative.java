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

/**
 * What else a stop can load for a later one while the rest of the plan stays (REQ-TRADE-060).
 *
 * @param commodityId the commodity
 * @param commodityName its name
 * @param buyStop the position of the stop it is bought at
 * @param sellStop the position of the stop it is sold at
 * @param sellTerminalId that stop's terminal
 * @param sellTerminalName that terminal's name
 * @param scu how much fits the free hold and cash, the stock and the demand
 * @param purchasePrice the expected price per SCU paid
 * @param salePrice the expected price per SCU received
 * @param cautiousPurchasePrice the purchase price per SCU with the safety margin
 * @param cautiousSalePrice the sale price per SCU with the safety margin
 * @param profit what it is expected to add
 * @param cautiousProfit what it adds with the safety margin
 */
public record TradeRouteAlternative(
    @NotNull UUID commodityId,
    @NotNull String commodityName,
    int buyStop,
    int sellStop,
    @NotNull UUID sellTerminalId,
    @NotNull String sellTerminalName,
    int scu,
    @NotNull BigDecimal purchasePrice,
    @NotNull BigDecimal salePrice,
    @NotNull BigDecimal cautiousPurchasePrice,
    @NotNull BigDecimal cautiousSalePrice,
    @NotNull BigDecimal profit,
    @NotNull BigDecimal cautiousProfit) {}
