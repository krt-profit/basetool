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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What UEX reports about one commodity at one terminal, as stored.
 *
 * @param terminalId the terminal
 * @param commodityId the commodity
 * @param purchasePrice the price per SCU a member pays, or {@code null} when it is not sold there
 * @param stock the SCU in stock, or {@code null} when unknown
 * @param stockGrade the inventory grade of the purchase side, 1 for empty to 7 for full
 * @param salePrice the price per SCU a member gets, or {@code null} when it is not bought there
 * @param demand the SCU the terminal buys, or {@code null} when unknown
 * @param saleStock the SCU of the terminal's sell stock, or {@code null} when unknown
 * @param saleGrade the inventory grade of the sale side, 1 for empty to 7 for full
 * @param reportedAt when UEX's data was reported, or {@code null} when unknown
 */
public record TradeOfferFacts(
    @NotNull UUID terminalId,
    @NotNull UUID commodityId,
    @Nullable BigDecimal purchasePrice,
    @Nullable Long stock,
    @Nullable Integer stockGrade,
    @Nullable BigDecimal salePrice,
    @Nullable Long demand,
    @Nullable Long saleStock,
    @Nullable Integer saleGrade,
    @Nullable Instant reportedAt) {}
