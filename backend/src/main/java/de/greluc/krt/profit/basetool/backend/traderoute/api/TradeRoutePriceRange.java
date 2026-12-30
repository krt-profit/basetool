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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceRange;
import java.math.BigDecimal;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Between which prices a trade's price moved since the last patch; a hint, from which nothing is
 * computed (REQ-TRADE-199).
 *
 * @param state what is known
 * @param low the lowest price in aUEC per SCU, {@code null} while the state is unknown
 * @param high the highest price in aUEC per SCU, {@code null} while the state is unknown
 * @param beforePatch whether the last report is from before the patch
 */
public record TradeRoutePriceRange(
    @NotNull TradePriceRange.State state,
    @Nullable BigDecimal low,
    @Nullable BigDecimal high,
    boolean beforePatch) {}
