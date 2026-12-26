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
import de.greluc.krt.profit.basetool.frontend.loadout.model.ComparableLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutShareDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutShareReportRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutTakeOverRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedLoadoutRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.TakeOverShipDto;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/**
 * Typed backend client of shared loadouts (REQ-LOADOUT-037). The code travels in the request body
 * only. A read or write answers {@code null} when the backend sent no body.
 */
@Service
@RequiredArgsConstructor
public class LoadoutShareBackendClient {

  private static final String SHARE = "/api/v1/loadouts/{loadoutId}/share";
  private static final String SHARED = "/api/v1/loadouts/shared";

  private static final ParameterizedTypeReference<List<TakeOverShipDto>> SHIPS =
      new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<List<ComparableLoadoutDto>> COMPARABLE =
      new ParameterizedTypeReference<>() {};

  private final BackendApiClient backendApiClient;

  /**
   * Shares one of the caller's loadouts, or reads its running share.
   *
   * @param loadoutId the loadout
   * @return the share with its code
   */
  public @Nullable LoadoutShareDto share(@NotNull UUID loadoutId) {
    return backendApiClient.put(SHARE, null, LoadoutShareDto.class, loadoutId);
  }

  /**
   * Ends the share of one of the caller's loadouts.
   *
   * @param loadoutId the loadout
   */
  public void endShare(@NotNull UUID loadoutId) {
    backendApiClient.delete(SHARE, Void.class, loadoutId);
  }

  /**
   * Reads the loadout a code opens. Every call spends one lookup of the caller's budget.
   *
   * @param code the code
   * @param basisLoadoutId an own loadout to compare with, or {@code null} for none
   * @return the loadout as everyone with the code reads it
   */
  public @Nullable SharedLoadoutDto shared(@NotNull String code, @Nullable UUID basisLoadoutId) {
    return backendApiClient.post(
        SHARED, new SharedLoadoutRequest(code, basisLoadoutId), SharedLoadoutDto.class);
  }

  /**
   * Lists the caller's stored loadouts of a ship type.
   *
   * @param shipTypeId the ship type
   * @return the loadouts a shared one of that type can be compared with
   */
  public @Nullable List<ComparableLoadoutDto> comparable(@NotNull UUID shipTypeId) {
    return backendApiClient.get(
        SHARED + "/comparable?shipTypeId={shipTypeId}", COMPARABLE, shipTypeId);
  }

  /**
   * Lists the caller's ships of a type.
   *
   * @param shipTypeId the ship type
   * @return the ships a shared loadout of that type can be taken over onto
   */
  public @Nullable List<TakeOverShipDto> takeOverShips(@NotNull UUID shipTypeId) {
    return backendApiClient.get(SHARED + "/ships?shipTypeId={shipTypeId}", SHIPS, shipTypeId);
  }

  /**
   * Copies a shared loadout onto one of the caller's ships.
   *
   * @param request the code, the ship and the name
   * @return the new loadout
   */
  public @Nullable LoadoutDto takeOver(@NotNull LoadoutTakeOverRequest request) {
    return backendApiClient.post(SHARED + "/take-over", request, LoadoutDto.class);
  }

  /**
   * Reports a shared loadout to the administrators.
   *
   * @param request the code and the sentence
   */
  public void report(@NotNull LoadoutShareReportRequest request) {
    backendApiClient.post(SHARED + "/reports", request, Void.class);
  }
}
