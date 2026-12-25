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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Answers which loadouts the ships of a mission fly with (REQ-MISSION-040, REQ-LOADOUT-033).
 *
 * <p>It does not check access: the caller must check that the reader may see the mission and the
 * loadouts before it shows anything of them.
 */
public interface MissionLoadoutReader {

  /**
   * Reads the loadouts of a mission's ships with one query, whoever asks.
   *
   * @param missionId the mission
   * @return one entry per unit with a ship, by unit id; a ship whose owner is not on the roster is
   *     left out, and an unknown, completed or cancelled mission has none
   */
  @NotNull
  @Unmodifiable
  List<MissionShipLoadout> of(@NotNull UUID missionId);
}
