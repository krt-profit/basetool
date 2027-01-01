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

import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a hangar ship's loadout means for a journey (REQ-LOADOUT-044).
 *
 * @param loadoutId the loadout that counts, or {@code null} for the default one
 * @param chosenGone whether the ship no longer has the chosen loadout, so the active one counts
 * @param drive the quantum drive the ship flies with
 * @param cargo what it carries
 * @param standIns the slots on which the factory part counts instead of what the loadout sets, in
 *     game order
 * @param freightGrids the individual freight grids, empty when incomplete
 */
public record ShipOutfit(
    @Nullable UUID loadoutId,
    boolean chosenGone,
    @NotNull ShipDrive drive,
    @NotNull OutfitCargo cargo,
    @NotNull @Unmodifiable List<StandInPart> standIns,
    @NotNull @Unmodifiable List<FreightGrid> freightGrids) {

  /**
   * Describes a ship without individual grid data.
   *
   * @param loadoutId the loadout that counts
   * @param chosenGone whether the chosen loadout is gone
   * @param drive the quantum drive
   * @param cargo what the ship carries
   * @param standIns the slots with a factory part standing in
   */
  public ShipOutfit(
      @Nullable UUID loadoutId,
      boolean chosenGone,
      @NotNull ShipDrive drive,
      @NotNull OutfitCargo cargo,
      @NotNull List<StandInPart> standIns) {
    this(loadoutId, chosenGone, drive, cargo, standIns, List.of());
  }

  /** Copies the lists. */
  public ShipOutfit {
    standIns = List.copyOf(standIns);
    freightGrids = List.copyOf(freightGrids);
  }
}
