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

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A member's saved route with its content.
 *
 * @param id its id
 * @param name the member's name for it
 * @param note the member's note, or {@code null}
 * @param labelVersion the counter of name and note
 * @param contentVersion the counter of request, stops and snapshot
 * @param lastOpenedAt when it was opened last, or saved
 * @param request what it was computed for
 * @param ships what it counts with for each ship
 * @param route the route as it was computed last
 * @param dataVersion the data it was computed on
 * @param loadoutCounting whether a stored loadout of the member counts in it, by the choice of its
 *     request today or in the snapshot (REQ-LXCH-010)
 */
public record SavedRouteView(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable String note,
    long labelVersion,
    long contentVersion,
    @NotNull Instant lastOpenedAt,
    @NotNull RouteRequest request,
    @NotNull @Unmodifiable List<RouteJobShip> ships,
    @With @NotNull TradeRoute route,
    @NotNull String dataVersion,
    boolean loadoutCounting)
    implements LoadoutCounting {}
