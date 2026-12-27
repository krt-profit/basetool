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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import de.greluc.krt.profit.basetool.backend.loadout.api.AssignedShip;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A unit's ship with what its owner chose for the mission.
 *
 * @param unitId the unit
 * @param unitName the unit's name
 * @param shipId the ship
 * @param shipTypeName the name of the ship's type
 * @param ownerId the ship's owner
 * @param ownerOnRoster whether the owner is a registered participant
 * @param chosenId the loadout chosen for this ship, or {@code null}
 * @param choiceVersion the counter of the unit's choice, or {@code null} while it never had one
 */
record CircleShip(
    @NotNull UUID unitId,
    @NotNull String unitName,
    @NotNull UUID shipId,
    @NotNull String shipTypeName,
    @NotNull UUID ownerId,
    boolean ownerOnRoster,
    @Nullable UUID chosenId,
    @Nullable Long choiceVersion) {

  /**
   * Tells the circle what the ship flies with.
   *
   * @param reader the reading member, or {@code null} without one
   * @return the ship, without a loadout while its owner is not on the roster
   */
  @NotNull
  AssignedShip shownTo(@Nullable UUID reader) {
    if (!ownerOnRoster) {
      return new AssignedShip(unitId, unitName, shipId, shipTypeName, null, null);
    }
    return new AssignedShip(
        unitId,
        unitName,
        shipId,
        shipTypeName,
        chosenId == null ? new LoadoutChoice.Active() : new LoadoutChoice.Stored(chosenId),
        ownerId.equals(reader)
            ? new AssignedShip.OwnChoice(chosenId, choiceVersion == null ? 0 : choiceVersion)
            : null);
  }
}
