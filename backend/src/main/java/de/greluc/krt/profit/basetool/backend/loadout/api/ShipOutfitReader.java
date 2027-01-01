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
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Answers what the loadouts of hangar ships mean for a journey (REQ-LOADOUT-044). */
public interface ShipOutfitReader {

  /** The most ships one read answers for. */
  int MAX_SHIPS = 10;

  /**
   * Reads the drive and the cargo of some ships with a number of queries that does not depend on
   * how many there are. The caller checks who may ask about a ship.
   *
   * @param choices the loadout each ship flies with, by ship
   * @return the answer by ship; a ship the hangar does not hold is absent
   * @throws IllegalArgumentException when more than {@link #MAX_SHIPS} ships are asked for
   */
  @NotNull
  @Unmodifiable
  Map<UUID, ShipOutfit> read(@NotNull Map<UUID, LoadoutChoice> choices);

  /**
   * Reads cargo alone for the caller's authorised ships in a batch.
   *
   * @param choices the loadout of each ship
   * @return cargo by ship, omitting ships outside the hangar
   * @throws IllegalArgumentException when more than {@link #MAX_SHIPS} ships are asked for
   */
  @NotNull
  @Unmodifiable
  Map<UUID, OutfitCargo> cargoOf(@NotNull Map<UUID, LoadoutChoice> choices);

  /**
   * Reads the default freight grids in one batch.
   *
   * @param typeIds the ship types
   * @return the grids by type, empty when incomplete
   * @throws IllegalArgumentException when more than {@link #MAX_SHIPS} types are asked for
   */
  @NotNull
  @Unmodifiable
  Map<UUID, List<FreightGrid>> factoryGrids(@NotNull Set<UUID> typeIds);
}
