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
import de.greluc.krt.profit.basetool.frontend.loadout.model.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ComparableLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCalculationDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCalculationRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCandidatesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCandidatesRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutComparisonRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutMoveDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutMoveRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSwapDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSwapRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValueReportRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipLoadoutsDto;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/**
 * Typed backend client of the caller's own ship loadouts (REQ-LOADOUT-027) over {@link
 * BackendApiClient}. A read or write answers {@code null} when the backend sent no body.
 */
@Service
@RequiredArgsConstructor
public class LoadoutBackendClient {

  private static final String LOADOUT = "/api/v1/loadouts/{loadoutId}";
  private static final String SHIP = "/api/v1/loadouts/ships/{shipId}";

  private static final ParameterizedTypeReference<List<LoadoutPartDto>> PAINTS =
      new ParameterizedTypeReference<>() {};
  private static final ParameterizedTypeReference<List<ComparableLoadoutDto>> COMPARABLE =
      new ParameterizedTypeReference<>() {};

  private final BackendApiClient backendApiClient;

  /**
   * Reads the loadouts of one of the caller's ships.
   *
   * @param shipId the ship
   * @return the loadouts and which one is active
   */
  public @Nullable ShipLoadoutsDto ofShip(@NotNull UUID shipId) {
    return backendApiClient.get(SHIP, ShipLoadoutsDto.class, shipId);
  }

  /**
   * Reads what a loadout sets.
   *
   * @param loadoutId the loadout
   * @return its slots, paint and weapon assignments
   */
  public @Nullable LoadoutEquipmentDto equipment(@NotNull UUID loadoutId) {
    return backendApiClient.get(LOADOUT + "/equipment", LoadoutEquipmentDto.class, loadoutId);
  }

  /**
   * Moves an entry with everything below it to another slot.
   *
   * @param loadoutId the loadout
   * @param request the two slots, the confirmation and the counter last read
   * @return the loadout after the move with what stayed behind
   */
  public @Nullable LoadoutMoveDto move(
      @NotNull UUID loadoutId, @NotNull LoadoutMoveRequest request) {
    return backendApiClient.post(LOADOUT + "/moves", request, LoadoutMoveDto.class, loadoutId);
  }

  /**
   * Resolves some slots of a ship; without any it is the default loadout.
   *
   * @param shipId the ship
   * @param request the slots, the paint and the weapon assignments
   * @return every slot with the part that counts
   */
  public @Nullable LoadoutPreviewDto preview(
      @NotNull UUID shipId, @NotNull LoadoutPreviewRequest request) {
    return backendApiClient.post(SHIP + "/preview", request, LoadoutPreviewDto.class, shipId);
  }

  /**
   * Computes the values of some slots of a ship.
   *
   * @param shipId the ship
   * @param request the slots
   * @return the values
   */
  public @Nullable LoadoutCalculationDto calculate(
      @NotNull UUID shipId, @NotNull LoadoutCalculationRequest request) {
    return backendApiClient.post(
        SHIP + "/calculation", request, LoadoutCalculationDto.class, shipId);
  }

  /**
   * Lists the caller's stored loadouts that a loadout of a ship can be compared with.
   *
   * @param shipId the ship
   * @return the loadouts of its type, those of the ship first
   */
  public @Nullable List<ComparableLoadoutDto> comparable(@NotNull UUID shipId) {
    return backendApiClient.get(SHIP + "/comparison", COMPARABLE, shipId);
  }

  /**
   * Computes the values a loadout on view is compared with.
   *
   * @param shipId the ship
   * @param request the basis and the loadout on view
   * @return the values of the basis
   */
  public @Nullable LoadoutValuesDto compare(
      @NotNull UUID shipId, @NotNull LoadoutComparisonRequest request) {
    return backendApiClient.post(SHIP + "/comparison", request, LoadoutValuesDto.class, shipId);
  }

  /**
   * Reports a wrong value of a loadout.
   *
   * @param loadoutId the loadout
   * @param request the value, the number the game showed and the slots on view
   */
  public void reportValue(@NotNull UUID loadoutId, @NotNull LoadoutValueReportRequest request) {
    backendApiClient.post(LOADOUT + "/value-reports", request, Void.class, loadoutId);
  }

  /**
   * Lists the parts a slot of a ship takes.
   *
   * @param shipId the ship
   * @param request the slot and the slots the member sets
   * @return the parts with their values
   */
  public @Nullable LoadoutCandidatesDto candidates(
      @NotNull UUID shipId, @NotNull LoadoutCandidatesRequest request) {
    return backendApiClient.post(SHIP + "/candidates", request, LoadoutCandidatesDto.class, shipId);
  }

  /**
   * Lists the paints of a ship's type.
   *
   * @param shipId the ship
   * @return the paints by name
   */
  public @Nullable List<LoadoutPartDto> paints(@NotNull UUID shipId) {
    return backendApiClient.get(SHIP + "/paints", PAINTS, shipId);
  }

  /**
   * Works out what a new part on a slot takes over from the one it replaces. It stores nothing.
   *
   * @param loadoutId the loadout
   * @param request the slots the member sets and the swap
   * @return the slots after the swap and the parts that are gone with it
   */
  public @Nullable LoadoutSwapDto planSwap(
      @NotNull UUID loadoutId, @NotNull LoadoutSwapRequest request) {
    return backendApiClient.post(LOADOUT + "/swap-plan", request, LoadoutSwapDto.class, loadoutId);
  }

  /**
   * Replaces everything a loadout sets.
   *
   * @param loadoutId the loadout
   * @param request the slots, the paint, the weapon assignments and the counter last read
   * @return what the loadout sets now
   */
  public @Nullable LoadoutEquipmentDto saveEquipment(
      @NotNull UUID loadoutId, @NotNull LoadoutEquipmentRequest request) {
    return backendApiClient.put(
        LOADOUT + "/equipment", request, LoadoutEquipmentDto.class, loadoutId);
  }

  /**
   * Creates a loadout that equals the default loadout.
   *
   * @param shipId the ship
   * @param request its name and link
   * @return the created loadout
   */
  public @Nullable LoadoutDto create(@NotNull UUID shipId, @NotNull LoadoutCreateRequest request) {
    return backendApiClient.post(SHIP, request, LoadoutDto.class, shipId);
  }

  /**
   * Copies a loadout on the same ship.
   *
   * @param loadoutId the loadout to copy
   * @param request the name of the copy
   * @return the copy
   */
  public @Nullable LoadoutDto copy(@NotNull UUID loadoutId, @NotNull LoadoutCopyRequest request) {
    return backendApiClient.post(LOADOUT + "/copies", request, LoadoutDto.class, loadoutId);
  }

  /**
   * Changes a loadout's name and link.
   *
   * @param loadoutId the loadout
   * @param request the name, the link and the counter the page last read
   * @return the changed loadout
   */
  public @Nullable LoadoutDto label(@NotNull UUID loadoutId, @NotNull LoadoutLabelRequest request) {
    return backendApiClient.put(LOADOUT + "/label", request, LoadoutDto.class, loadoutId);
  }

  /**
   * Marks a loadout as the active one of its ship, or none.
   *
   * @param shipId the ship
   * @param request the loadout and the counter the page last read
   * @return the active loadout
   */
  public @Nullable ActiveLoadoutDto activate(
      @NotNull UUID shipId, @NotNull ActiveLoadoutRequest request) {
    return backendApiClient.put(SHIP + "/active", request, ActiveLoadoutDto.class, shipId);
  }

  /**
   * Deletes a loadout with its notes.
   *
   * @param loadoutId the loadout
   */
  public void delete(@NotNull UUID loadoutId) {
    backendApiClient.delete(LOADOUT, Void.class, loadoutId);
  }
}
