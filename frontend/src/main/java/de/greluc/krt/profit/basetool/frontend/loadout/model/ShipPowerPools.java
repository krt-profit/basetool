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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The power pools of a ship (REQ-P4K-119).
 *
 * @param maxDefaultDistribution whether the ship distributes its power at most by default, or
 *     {@code null} when unstated
 * @param pools the pools in slot order, empty for a ship without one
 */
@DtoMirror
public record ShipPowerPools(
    @Nullable Boolean maxDefaultDistribution, @NotNull @Unmodifiable List<PowerPool> pools) {

  /**
   * Copies the lists.
   *
   * @param maxDefaultDistribution whether the ship distributes its power at most by default
   * @param pools the pools in slot order
   */
  public ShipPowerPools {
    pools = List.copyOf(pools);
  }
}
