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

/** Lists a member's stored loadouts and tells which of their ships have which of them. */
public interface StoredLoadouts {

  /**
   * Finds the ship of some loadouts of a member.
   *
   * @param loadoutIds the loadouts
   * @param ownerId the member
   * @return the ship by loadout; another member's loadout is absent like one that does not exist
   */
  @NotNull
  @Unmodifiable
  Map<UUID, UUID> shipsOf(@NotNull Set<UUID> loadoutIds, @NotNull UUID ownerId);

  /**
   * Finds the ships of a member that fly with a stored loadout.
   *
   * @param shipIds the ships to look at
   * @param ownerId the member
   * @return those of them the member owns and has given an active loadout
   */
  @NotNull
  @Unmodifiable
  Set<UUID> withActiveLoadout(@NotNull Set<UUID> shipIds, @NotNull UUID ownerId);

  /**
   * Lists the loadouts of the requested ships a member owns.
   *
   * @param shipIds the ships
   * @param ownerId the member
   * @return the loadouts, the oldest of a ship first
   */
  @NotNull
  @Unmodifiable
  List<StoredLoadout> ofShips(@NotNull Set<UUID> shipIds, @NotNull UUID ownerId);
}
