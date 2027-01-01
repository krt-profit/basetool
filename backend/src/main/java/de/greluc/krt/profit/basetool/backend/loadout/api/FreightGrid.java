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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Capacity and box sizes of one known cargo grid for route planning (REQ-TRADE-018).
 *
 * @param capacityScu the volume of the grid in SCU
 * @param containerScu the supported sizes in SCU
 */
public record FreightGrid(double capacityScu, @NotNull @Unmodifiable List<Double> containerScu) {
  /** Copies the supported sizes. */
  public FreightGrid {
    containerScu = List.copyOf(containerScu);
  }
}
