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

package de.greluc.krt.profit.basetool.frontend.traderoute.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.Set;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code RoutePlaceFilters}: where the stops of a route may lie
 * (REQ-TRADE-023). A value left out means a fresh form's.
 *
 * @param starSystemIds the star systems stops may lie in; empty for all
 * @param locationKinds the kinds of place, all when left out
 * @param loadingModes the loading modes a stop must offer one of, all when left out
 * @param refuellingOnly whether only stops with refuelling count
 * @param armisticeOnly whether only stops in armistice zones count
 * @param monitoring which stops count by their monitoring
 */
@DtoMirror
public record RoutePlaceFilters(
    Set<UUID> starSystemIds,
    Set<String> locationKinds,
    Set<String> loadingModes,
    boolean refuellingOnly,
    boolean armisticeOnly,
    @BackendEnumAsString String monitoring) {}
