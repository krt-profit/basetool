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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import java.math.BigDecimal;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Repository projection of one material at a non-hidden terminal that buys or sells it.
 *
 * @param materialId the material
 * @param name its name
 * @param nameDe its German name, or {@code null}
 * @param categoryId its category, or {@code null}
 * @param categoryName the category's name, or {@code null}
 * @param categoryVersion the category's version, or {@code null}
 * @param isIllegal 1 for contraband
 * @param isVolatileQt 1 when it decays during quantum travel
 * @param isVolatileTime 1 when it decays over time
 * @param priceBuy the last reported purchase price in aUEC per SCU, or {@code null}
 * @param priceBuyAvg UEX's average purchase price in aUEC per SCU, or {@code null}
 * @param priceSell the last reported sale price in aUEC per SCU, or {@code null}
 * @param priceSellAvg UEX's average sale price in aUEC per SCU, or {@code null}
 */
public record MaterialTradeRow(
    UUID materialId,
    String name,
    @Nullable String nameDe,
    @Nullable UUID categoryId,
    @Nullable String categoryName,
    @Nullable Long categoryVersion,
    @Nullable Integer isIllegal,
    @Nullable Integer isVolatileQt,
    @Nullable Integer isVolatileTime,
    @Nullable BigDecimal priceBuy,
    @Nullable BigDecimal priceBuyAvg,
    @Nullable BigDecimal priceSell,
    @Nullable BigDecimal priceSellAvg) {}
