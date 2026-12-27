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

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Decides who reads the loadouts of a mission's ships: whoever may manage the mission and its
 * registered participants, until it is completed or cancelled (REQ-LOADOUT-033). The mission module
 * implements it.
 */
public interface MissionCircleShips {

  /**
   * Refuses everyone outside the circle, for an unknown and a finished mission alike.
   *
   * @param missionId the mission
   * @throws NotFoundException when the caller does not belong to the circle of an open mission
   */
  void requireReader(@NotNull UUID missionId);

  /**
   * Lists the ships of the mission with the loadouts the circle reads.
   *
   * @param missionId the mission
   * @return one entry per unit with a ship, by unit name
   * @throws NotFoundException when the caller does not belong to the circle of an open mission
   */
  @NotNull
  @Unmodifiable
  List<AssignedShip> shipsOf(@NotNull UUID missionId);
}
