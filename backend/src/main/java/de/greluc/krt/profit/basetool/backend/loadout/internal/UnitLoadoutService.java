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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.UnitOverviewShips;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the active loadouts of the ships the unit overview lists to the caller with their owner
 * (REQ-LOADOUT-033, REQ-HANGAR-003). The hangar module decides which ships these are.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UnitLoadoutService {

  private final UnitOverviewShips ships;
  private final KeyValuesReader keyValues;
  private final CircleLoadoutReader loadouts;

  /**
   * Computes the lines of the owner rows of a ship type.
   *
   * @param shipTypeId the ship type
   * @return one line per ship the caller reaches, by ship id
   */
  public @NotNull @Unmodifiable List<ShipKeyValuesDto> ofType(@NotNull UUID shipTypeId) {
    return keyValues.of(
        ships.ofType(shipTypeId).stream()
            .collect(Collectors.toMap(Ship::getId, _ -> new LoadoutChoice.Active())));
  }

  /**
   * Reads the active loadout of a ship, the default one without a mark.
   *
   * @param shipId the ship
   * @return the loadout without what is private
   * @throws NotFoundException when the overview lists no such ship to the caller, or its type
   *     carries no loadouts
   */
  public @NotNull CircleLoadoutDto read(@NotNull UUID shipId) {
    return loadouts.read(
        Entities.require(ships.find(shipId), LoadoutShips.SHIP_NOT_FOUND),
        new LoadoutChoice.Active());
  }
}
