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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import org.jetbrains.annotations.NotNull;

/**
 * The space a cargo item takes in a cargo grid, as its attachment states it (p4kx {@code
 * inventoryOccupancyVolume} and {@code inventoryOccupancyDimensions}, REQ-P4K-104).
 *
 * @param scu the occupancy volume in SCU, positive
 * @param box the occupancy dimensions
 */
record P4kCargoShape(double scu, @NotNull P4kCargoBox box) {}
