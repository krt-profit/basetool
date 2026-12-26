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

import de.greluc.krt.profit.basetool.backend.kernel.Permissions;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.internal.CircleLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.ShipKeyValuesDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.UnitLoadoutService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for the active loadouts behind the owner rows of the unit overview
 * (REQ-LOADOUT-033, REQ-LOADOUT-034). The gate is that of the overview; which ships are answered
 * for follows officer reach per ship, and a ship out of reach reads as missing.
 */
@RestController
@RequestMapping("/api/v1/loadouts/unit-ships")
@RequiredArgsConstructor
@PreAuthorize(UnitLoadoutController.HANGAR_ACCESS)
@Tag(
    name = "Unit loadouts",
    description = "Active loadouts as officers of a ship's unit read them.")
@SecurityRequirement(name = "bearer-jwt")
public class UnitLoadoutController {

  /** The authorities that open the unit overview. */
  static final String HANGAR_ACCESS =
      "hasAnyAuthority('"
          + Permissions.HANGAR_READ
          + "','"
          + Permissions.HANGAR_WRITE
          + "','"
          + Roles.ROLE_PREFIX
          + Roles.ADMIN
          + "')";

  private final UnitLoadoutService loadouts;

  /**
   * Reads the lines of the ships of one type.
   *
   * @param shipTypeId the ship type
   * @return one line per ship the caller reaches as an officer
   */
  @GetMapping
  @Operation(summary = "Read damage, shield and the other key values of a unit's ships of a type.")
  @ApiResponse(
      responseCode = "200",
      description = "One line per ship the caller reaches; none when there is none.")
  public List<ShipKeyValuesDto> readUnitLoadoutLines(@RequestParam UUID shipTypeId) {
    return loadouts.ofType(shipTypeId);
  }

  /**
   * Reads the active loadout of one ship.
   *
   * @param shipId the ship
   * @return the loadout without what is private
   */
  @GetMapping("/{shipId}")
  @Operation(
      summary = "Read the active loadout of a unit's ship.",
      description = "The default loadout of the ship type when none is active.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The loadout with its values."),
    @ApiResponse(
        responseCode = "404",
        description = "No such ship within reach, or its type carries no loadouts.")
  })
  public CircleLoadoutDto readUnitLoadout(@PathVariable UUID shipId) {
    return loadouts.read(shipId);
  }
}
