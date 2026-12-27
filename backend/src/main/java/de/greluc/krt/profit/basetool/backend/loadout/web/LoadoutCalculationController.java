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

import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutCalculationDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutCalculationRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutCalculationService;
import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Computes what the slots of the caller's own ships add up to (REQ-LCALC-007). */
@RestController
@RequestMapping("/api/v1/loadouts/ships/{shipId}/calculation")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Loadouts", description = "The loadouts a member keeps for the ships of their hangar.")
@SecurityRequirement(name = "bearer-jwt")
public class LoadoutCalculationController {

  private final LoadoutCalculationService calculations;

  /**
   * Computes the slots as the editor holds them. It writes nothing.
   *
   * @param shipId the ship
   * @param request the slots the member sets, unsaved ones included
   * @param userId the caller, from the token
   * @return the values, with the Build and the formula version they rest on
   */
  @PostMapping
  @Operation(
      summary = "Compute what the slots of an own ship add up to.",
      description =
          "Writes nothing. A part the fit rule refuses counts as the factory part and is named.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The values; none for a dormant loadout."),
    @ApiResponse(
        responseCode = "400",
        description = "LOADOUT_SLOT_NAMED_TWICE, LOADOUT_ITEM_UNKNOWN or a refused quality."),
    @ApiResponse(responseCode = "404", description = "The caller has no such ship.")
  })
  public LoadoutCalculationDto calculateLoadout(
      @PathVariable UUID shipId,
      @Valid @RequestBody LoadoutCalculationRequest request,
      @CurrentUserId UUID userId) {
    return calculations.calculate(userId, shipId, request);
  }
}
