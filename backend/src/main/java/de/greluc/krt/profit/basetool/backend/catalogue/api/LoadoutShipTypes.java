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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Tells which ship types carry loadouts of hangar ships (REQ-LOADOUT-014). */
public interface LoadoutShipTypes {

  /**
   * Whether ships of a type carry loadouts: the type is no concept ship and the import stored a
   * port tree for it.
   *
   * @param shipType the ship type
   * @return {@code true} when a ship of the type carries loadouts
   */
  boolean carriesLoadouts(@NotNull ShipType shipType);

  /**
   * Tells which of some ship types carry loadouts, with a number of queries that does not depend on
   * how many there are.
   *
   * @param shipTypeIds the ship types
   * @return those whose ships carry loadouts
   */
  @NotNull
  @Unmodifiable
  Set<UUID> carrying(@NotNull Collection<UUID> shipTypeIds);
}
