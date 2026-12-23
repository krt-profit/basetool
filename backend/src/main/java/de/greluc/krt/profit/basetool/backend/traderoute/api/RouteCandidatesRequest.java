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

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Asks for the best terminals for one more stop (REQ-TRADE-044, block 3).
 *
 * @param edit the route; without a base and without stops it starts at the request's start terminal
 * @param position the position of the new stop, counted from zero
 * @param holdEarlierCargo whether what is bought before the former last stop stays, only for an
 *     appended stop (REQ-TRADE-056)
 * @param soldCommodityId the commodity the new stop has to buy, or {@code null} for any
 */
public record RouteCandidatesRequest(
    @NotNull @Valid RouteEdit edit,
    @Min(0) int position,
    boolean holdEarlierCargo,
    @Nullable UUID soldCommodityId) {}
