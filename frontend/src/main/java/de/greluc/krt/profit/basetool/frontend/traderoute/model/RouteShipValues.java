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

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;

/**
 * Frontend mirror of the backend {@code RouteShipValues}: what a ship can do on a route, as
 * explicit values that need neither its hangar ship nor its loadout (REQ-TRADE-087).
 *
 * @param scu its whole hold, the reserve included
 * @param containerSizes the box sizes it takes in SCU, empty when nothing states them
 * @param scuEstimated whether the type's hold stands in, since the capacity of a cargo grid is not
 *     known (REQ-TRADE-018)
 * @param drive its quantum drive, or {@code null} when it is unknown
 */
@DtoMirror
public record RouteShipValues(
    int scu, List<Integer> containerSizes, boolean scuEstimated, RouteShipDrive drive) {}
