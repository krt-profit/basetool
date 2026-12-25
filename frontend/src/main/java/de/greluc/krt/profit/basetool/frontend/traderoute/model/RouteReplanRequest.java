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
import java.util.List;

/**
 * Frontend mirror of the backend {@code RouteReplanRequest}: asks for the cargo of a given stop
 * order (REQ-TRADE-044, block 1).
 *
 * @param edit the route
 * @param mode what happens to the base's cargo, planned anew when left out; every other mode needs
 *     a base
 * @param taken the alternatives to add, only with {@code RouteCargoMode#ADD} and required there
 */
@DtoMirror
public record RouteReplanRequest(
    RouteEdit edit, @BackendEnumAsString String mode, List<RouteTakenTrade> taken) {}
