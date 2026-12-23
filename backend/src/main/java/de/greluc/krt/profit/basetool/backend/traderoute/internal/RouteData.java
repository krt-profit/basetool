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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import org.jetbrains.annotations.NotNull;

/**
 * One data version: everything a computation reads (REQ-TRADE-043). It never changes, so a job that
 * holds it finishes on the data it started with.
 *
 * @param snapshot the terminals, commodities and offers
 * @param geometry the distances between the terminals
 * @param version a digest that is equal exactly for equal data, on every replica
 */
public record RouteData(
    @NotNull RouteSnapshot snapshot, @NotNull TravelGeometry geometry, @NotNull String version) {}
