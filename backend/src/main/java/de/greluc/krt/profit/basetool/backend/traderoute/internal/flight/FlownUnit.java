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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The mission unit that flies a ship of a mission flight, frozen at the start (REQ-TRADE-136).
 *
 * @param unitId the mission unit
 * @param hangarShipId the hangar ship whose loadout the flight counts with, or {@code null} when it
 *     counts with a ship type or the ship has left the hangar
 * @param withLoadout whether the flight counts with a loadout, also after its ship left the hangar
 * @param loadoutDrive whether the drive comes from that loadout and not from the mission manager
 */
public record FlownUnit(
    @NotNull UUID unitId, @Nullable UUID hangarShipId, boolean withLoadout, boolean loadoutDrive) {

  /** A named hangar ship always counts with its loadout. */
  public FlownUnit {
    withLoadout = withLoadout || hangarShipId != null;
  }

  /**
   * Whether the unit still brings what the flight counts with.
   *
   * @param shipToday the hangar ship whose loadout counts today, or {@code null} for a ship type
   * @return {@code false} for another ship and once the ship has left the hangar
   */
  public boolean flies(@Nullable UUID shipToday) {
    return Objects.equals(hangarShipId, shipToday) && withLoadout == (shipToday != null);
  }

  /**
   * Forgets the hangar ship when it is one of some ships.
   *
   * @param gone the ships that left the hangar
   * @return the unit, which still counts with a loadout
   */
  @NotNull
  FlownUnit without(@NotNull Set<UUID> gone) {
    return hangarShipId != null && gone.contains(hangarShipId)
        ? new FlownUnit(unitId, null, withLoadout, loadoutDrive)
        : this;
  }
}
