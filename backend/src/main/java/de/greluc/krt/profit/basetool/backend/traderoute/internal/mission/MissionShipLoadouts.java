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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Decides which loadout each hangar ship flies a mission with (REQ-TRADE-099): the one its owner
 * marked as active.
 */
@Component
class MissionShipLoadouts {

  /**
   * Chooses the loadouts of some hangar ships of one mission.
   *
   * @param ships the hangar ships
   * @return the choice of each ship
   */
  @NotNull
  @Unmodifiable
  Map<UUID, LoadoutChoice> choicesFor(@NotNull Collection<UUID> ships) {
    return ships.stream()
        .collect(
            Collectors.toUnmodifiableMap(Function.identity(), _ -> new LoadoutChoice.Active()));
  }
}
