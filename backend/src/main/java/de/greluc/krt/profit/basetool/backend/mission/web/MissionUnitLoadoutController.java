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

package de.greluc.krt.profit.basetool.backend.mission.web;

import de.greluc.krt.profit.basetool.backend.mission.internal.MissionLoadoutChoiceService;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionUnitLoadoutDto;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionUnitLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints with which a member chooses the loadout of an own ship for a mission
 * (REQ-MISSION-040). A unit without a ship of the caller answers 404, for managers and admins too.
 */
@RestController
@RequestMapping("/api/v1/missions/{missionId}/units/{unitId}/loadout")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Missions", description = "Mission management endpoints")
public class MissionUnitLoadoutController {

  private final MissionLoadoutChoiceService service;

  /**
   * Reads what the caller chose for a unit with an own ship.
   *
   * @param missionId the mission
   * @param unitId the unit
   * @param userId the caller, from the token
   * @return the choice and its counter
   */
  @GetMapping
  @Operation(
      summary = "Read the loadout the caller chose for an own ship in a mission.",
      description = "Without a choice loadoutId is null and the active loadout counts.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The choice and its counter."),
    @ApiResponse(responseCode = "404", description = "The unit carries no ship of the caller.")
  })
  public MissionUnitLoadoutDto readUnitLoadout(
      @PathVariable UUID missionId, @PathVariable UUID unitId, @CurrentUserId UUID userId) {
    return service.view(userId, missionId, unitId);
  }

  /**
   * Chooses a loadout for a unit with an own ship.
   *
   * @param missionId the mission
   * @param unitId the unit
   * @param request the loadout, or none, and the counter the caller last saw
   * @param userId the caller, from the token
   * @return the choice after the write
   */
  @PutMapping
  @Operation(
      summary = "Choose the loadout of an own ship for a mission.",
      description = "Only the ship's owner chooses. A null loadoutId takes the choice back.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The choice and its new counter."),
    @ApiResponse(
        responseCode = "404",
        description = "The unit carries no ship of the caller, or the ship has no such loadout."),
    @ApiResponse(
        responseCode = "409",
        description = "MISSION_FINISHED, LOADOUT_SHIP_TYPE_CARRIES_NONE or a stale counter.")
  })
  public MissionUnitLoadoutDto chooseUnitLoadout(
      @PathVariable UUID missionId,
      @PathVariable UUID unitId,
      @Valid @RequestBody MissionUnitLoadoutRequest request,
      @CurrentUserId UUID userId) {
    return service.choose(userId, missionId, unitId, request);
  }
}
