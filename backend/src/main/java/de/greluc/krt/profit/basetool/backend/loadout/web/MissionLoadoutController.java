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

package de.greluc.krt.profit.basetool.backend.loadout.web;

import de.greluc.krt.profit.basetool.backend.loadout.internal.CircleLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.MissionLoadoutService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.MissionShipLoadoutDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for the loadouts of the ships in a mission (REQ-LOADOUT-033, REQ-LOADOUT-034). The
 * service admits the mission's managers and registered participants until it ends; for everyone
 * else the mission reads as missing.
 */
@RestController
@RequestMapping("/api/v1/loadouts/missions/{missionId}")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Mission loadouts", description = "Loadouts as the circle of a mission reads them.")
@SecurityRequirement(name = "bearer-jwt")
public class MissionLoadoutController {

  private final MissionLoadoutService loadouts;

  /**
   * Tells whether the caller belongs to the circle, without reading a loadout.
   *
   * @param missionId the mission
   */
  @GetMapping("/access")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Check that the caller reads the loadouts of a mission.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The caller reads them."),
    @ApiResponse(responseCode = "404", description = "No such open mission for the caller.")
  })
  public void checkMissionLoadoutAccess(@PathVariable UUID missionId) {
    loadouts.requireReader(missionId);
  }

  /**
   * Lists a mission's ships with the key values of their loadouts.
   *
   * @param missionId the mission
   * @return one entry per unit with a ship
   */
  @GetMapping
  @Operation(
      summary = "Read the key values of the loadouts in a mission.",
      description =
          "A ship whose owner is not on the roster has no line. Only own ships name the choice.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "One entry per unit with a ship, by unit name."),
    @ApiResponse(responseCode = "404", description = "No such open mission for the caller.")
  })
  public List<MissionShipLoadoutDto> readMissionLoadoutLines(@PathVariable UUID missionId) {
    return loadouts.of(missionId);
  }

  /**
   * Reads the loadout of a unit's ship.
   *
   * @param missionId the mission
   * @param unitId the unit
   * @return the loadout without what is private
   */
  @GetMapping("/units/{unitId}")
  @Operation(
      summary = "Read the loadout a unit's ship flies with.",
      description = "The owner's choice for the mission, else the active or the default loadout.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The loadout with its values."),
    @ApiResponse(
        responseCode = "404",
        description = "No such open mission for the caller, or the unit shows no loadout.")
  })
  public CircleLoadoutDto readMissionLoadout(
      @PathVariable UUID missionId, @PathVariable UUID unitId) {
    return loadouts.read(missionId, unitId);
  }
}
