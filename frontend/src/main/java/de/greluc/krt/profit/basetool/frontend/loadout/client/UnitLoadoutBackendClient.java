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

package de.greluc.krt.profit.basetool.frontend.loadout.client;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.CircleLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipKeyValuesDto;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

/** Reads the active loadouts behind the owner rows of the unit overview (REQ-LOADOUT-033). */
@Component
@RequiredArgsConstructor
public class UnitLoadoutBackendClient {

  private static final String UNIT_SHIPS = "/api/v1/loadouts/unit-ships";
  private static final ParameterizedTypeReference<List<ShipKeyValuesDto>> LINES =
      new ParameterizedTypeReference<>() {};

  private final BackendApiClient backendApiClient;

  /**
   * Reads the lines of the ships of one type.
   *
   * @param shipTypeId the ship type
   * @return one line per ship within reach
   */
  public @NotNull List<ShipKeyValuesDto> ofType(@NotNull UUID shipTypeId) {
    List<ShipKeyValuesDto> lines =
        backendApiClient.get(UNIT_SHIPS + "?shipTypeId={shipTypeId}", LINES, shipTypeId);
    return lines == null ? List.of() : lines;
  }

  /**
   * Reads the active loadout of a ship.
   *
   * @param shipId the ship
   * @return the loadout
   */
  public @Nullable CircleLoadoutDto read(@NotNull UUID shipId) {
    return backendApiClient.get(UNIT_SHIPS + "/{shipId}", CircleLoadoutDto.class, shipId);
  }
}
