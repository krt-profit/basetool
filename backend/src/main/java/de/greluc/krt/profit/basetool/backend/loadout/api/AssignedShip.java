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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A ship in a unit of a mission with the loadout it flies with (REQ-LOADOUT-033).
 *
 * @param unitId the unit
 * @param unitName the unit's name
 * @param shipId the ship; another unit of the mission may carry it too
 * @param shipTypeName the name of the ship's type
 * @param choice the owner's choice for this mission, else the active loadout; {@code null} while
 *     the owner is not on the roster and the ship shows none
 * @param own what the caller chose, {@code null} unless the ship is the caller's and shows a
 *     loadout
 */
public record AssignedShip(
    @NotNull UUID unitId,
    @NotNull String unitName,
    @NotNull UUID shipId,
    @NotNull String shipTypeName,
    @Nullable LoadoutChoice choice,
    @Nullable OwnChoice own) {

  /**
   * The caller's choice for an own ship.
   *
   * @param loadoutId the chosen loadout, or {@code null} while the active one counts
   * @param version the counter the next choice echoes
   */
  public record OwnChoice(@Nullable UUID loadoutId, long version) {}
}
