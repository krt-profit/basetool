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
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.loadout.model.CircleLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MissionShipLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MissionUnitLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MissionUnitLoadoutRequest;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Reads the loadouts of a mission's ships and writes the owner's choice (REQ-LOADOUT-033). */
@Service
@RequiredArgsConstructor
public class MissionLoadoutBackendClient {

  private static final String MISSION = "/api/v1/loadouts/missions/{missionId}";
  private static final String CHOICE = "/api/v1/missions/{missionId}/units/{unitId}/loadout";
  private static final ParameterizedTypeReference<List<MissionShipLoadoutDto>> SHIPS =
      new ParameterizedTypeReference<>() {};

  private final BackendApiClient backendApiClient;

  /**
   * Asks whether the caller reads the loadouts of a mission's ships.
   *
   * @param missionId the mission
   * @return {@code false} for everyone outside the circle of an open mission
   */
  public boolean isReadable(@NotNull UUID missionId) {
    try {
      backendApiClient.get(MISSION + "/access", Void.class, missionId);
      return true;
    } catch (BackendServiceException refused) {
      SectionFallback.rethrowHandOff(refused);
      if (refused.getStatusCode() == HttpStatus.NOT_FOUND.value()) {
        return false;
      }
      throw refused;
    }
  }

  /**
   * Lists a mission's ships with the key values of their loadouts.
   *
   * @param missionId the mission
   * @return one entry per unit with a ship
   */
  public @NotNull List<MissionShipLoadoutDto> of(@NotNull UUID missionId) {
    List<MissionShipLoadoutDto> ships = backendApiClient.get(MISSION, SHIPS, missionId);
    return ships == null ? List.of() : ships;
  }

  /**
   * Reads the loadout a unit's ship flies with.
   *
   * @param missionId the mission
   * @param unitId the unit
   * @return the loadout
   */
  public @Nullable CircleLoadoutDto read(@NotNull UUID missionId, @NotNull UUID unitId) {
    return backendApiClient.get(
        MISSION + "/units/{unitId}", CircleLoadoutDto.class, missionId, unitId);
  }

  /**
   * Chooses the loadout of an own ship.
   *
   * @param missionId the mission
   * @param unitId the unit
   * @param request the loadout, or none, and the counter
   * @return the choice after the write
   */
  public @Nullable MissionUnitLoadoutDto choose(
      @NotNull UUID missionId, @NotNull UUID unitId, @NotNull MissionUnitLoadoutRequest request) {
    return backendApiClient.put(CHOICE, request, MissionUnitLoadoutDto.class, missionId, unitId);
  }
}
