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

import de.greluc.krt.profit.basetool.backend.loadout.api.FreightGrid;
import de.greluc.krt.profit.basetool.backend.loadout.api.OutfitCargo;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Anonymous grid information from a ship resolved for the current plan.
 *
 * @param factory whether to read the factory grids
 * @param asType whether the ship type supplies the cargo sizes
 * @param installed the individual grids of a selected outfit
 */
public record ShipGrids(
    boolean factory, boolean asType, @NotNull @Unmodifiable List<FreightGrid> installed) {
  /** Reads the factory layout of a catalogue ship. */
  public static final ShipGrids CATALOGUE = new ShipGrids(true, true, List.of());

  /** Copies the grids. */
  public ShipGrids {
    installed = List.copyOf(installed);
  }

  /**
   * Keeps only evidence needed for the loading checks.
   *
   * @param outfit the current outfit
   * @return the grid source without ship, drive or loadout identifiers
   */
  @NotNull
  public static ShipGrids of(@NotNull ShipOutfit outfit) {
    return new ShipGrids(
        outfit.loadoutId() == null,
        outfit.cargo() instanceof OutfitCargo.AsType,
        outfit.freightGrids());
  }
}
