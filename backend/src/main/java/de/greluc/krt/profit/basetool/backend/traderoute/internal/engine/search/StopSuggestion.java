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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A terminal for one more stop with the route it gives.
 *
 * @param route the route with the stop
 * @param onward the best hop after it, or {@code null} when none earns anything or none is asked
 *     for
 * @param rank its place by the route alone, counted from one, or {@code null} below the last shown
 * @param onwardRank its place with the hop, or {@code null} below the last shown or when none is
 *     asked for
 * @param overTimeLimit whether the route breaks the time limit
 * @param reachesMinimumProfit whether the route reaches the minimum profit
 */
public record StopSuggestion(
    @NotNull RoutePlan route,
    @Nullable OnwardHop onward,
    @Nullable Integer rank,
    @Nullable Integer onwardRank,
    boolean overTimeLimit,
    boolean reachesMinimumProfit) {}
