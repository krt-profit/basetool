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

package de.greluc.krt.profit.basetool.backend.mission.api;

import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Which hangar ships' loadouts a reader of a mission may see (REQ-LOADOUT-033, REQ-TRADE-104).
 *
 * @param reach how far they see beyond their own ships
 * @param ownShips the hangar ships they own; empty for a reader who sees every loadout
 */
public record LoadoutSight(@NotNull LoadoutReach reach, @NotNull Set<UUID> ownShips) {

  /** Copies the set. */
  public LoadoutSight {
    ownShips = Set.copyOf(ownShips);
  }

  /**
   * Whether the reader may see what a ship is or was fitted with.
   *
   * @param hangarShipId the ship as a plan or a flight holds it, or {@code null} once it left the
   *     hangar
   * @param flownToday the ship whose loadout counts for the unit now, or {@code null} when none
   *     does: the unit is gone or flies a type, the owner is not on the roster, or the mission is
   *     finished
   * @return {@code true} for the reader's own ship whatever the unit carries today
   */
  public boolean shows(@Nullable UUID hangarShipId, @Nullable UUID flownToday) {
    if (hangarShipId == null) {
      return reach == LoadoutReach.EVERY;
    }
    return switch (reach) {
      case EVERY -> true;
      case MISSION -> ownShips.contains(hangarShipId) || hangarShipId.equals(flownToday);
      case OWN -> ownShips.contains(hangarShipId);
    };
  }
}
