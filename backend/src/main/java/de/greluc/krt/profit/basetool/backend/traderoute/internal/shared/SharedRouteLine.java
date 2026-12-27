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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.shared;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A shared route as stored for the list, without its code.
 *
 * @param id its id
 * @param name what the member calls it
 * @param title its stops in order
 * @param stops how many stops it has
 * @param ships how many ships fly it
 * @param profit its profit in aUEC when it was shared
 * @param seconds its duration then; {@code null} when unknown
 * @param profitPerHour its profit per hour then; {@code null} when unknown
 * @param cautiousProfit its cautious profit then in aUEC (REQ-TRADE-200)
 * @param cautiousProfitPerHour its cautious profit per hour then; {@code null} when unknown
 * @param sharedAt when it was shared
 */
record SharedRouteLine(
    @NotNull UUID id,
    @NotNull String name,
    @NotNull String title,
    int stops,
    int ships,
    @NotNull BigDecimal profit,
    @Nullable Double seconds,
    @Nullable BigDecimal profitPerHour,
    @NotNull BigDecimal cautiousProfit,
    @Nullable BigDecimal cautiousProfitPerHour,
    @NotNull Instant sharedAt) {}
