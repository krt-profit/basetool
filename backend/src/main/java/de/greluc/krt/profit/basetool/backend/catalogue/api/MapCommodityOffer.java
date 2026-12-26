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
 * What a terminal pays and asks for a commodity (REQ-MAP-017).
 *
 * @param materialId the commodity
 * @param name its English name
 * @param nameDe its German game name, or {@code null}
 * @param buyPrice what a member pays there per SCU in aUEC, or {@code null} when none is sold
 * @param stock the SCU the terminal has to sell, or {@code null} when none is reported
 * @param sellPrice what a member gets there per SCU in aUEC, or {@code null} when it buys none
 * @param demand the SCU the terminal buys, or {@code null} when none is reported
 * @param reportedAt when UEX's data was reported, or {@code null} when unknown
 * @param age how old that is
 */
public record MapCommodityOffer(
    @NotNull UUID materialId,
    @NotNull String name,
    @Nullable String nameDe,
    @Nullable BigDecimal buyPrice,
    @Nullable Long stock,
    @Nullable BigDecimal sellPrice,
    @Nullable Long demand,
    @Nullable Instant reportedAt,
    @NotNull TradePriceAge age) {}
