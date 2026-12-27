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

import de.greluc.krt.profit.basetool.backend.loadout.internal.ComparableLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutComparisonRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutComparisonService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Answers what a loadout on the caller's own ship is compared with (REQ-LCALC-008). */
@RestController
@RequestMapping("/api/v1/loadouts/ships/{shipId}/comparison")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Loadouts", description = "The loadouts a member keeps for the ships of their hangar.")
@SecurityRequirement(name = "bearer-jwt")
public class LoadoutComparisonController {

  private final LoadoutComparisonService comparisons;

  /**
   * Lists the caller's stored loadouts of the ship's type.
   *
   * @param shipId the ship
   * @param userId the caller, from the token
   * @return the loadouts, those of the ship first
   */
  @GetMapping
  @Operation(summary = "List the own loadouts that a loadout of this ship can be compared with.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The loadouts of the ship type."),
    @ApiResponse(responseCode = "404", description = "The caller has no such ship.")
  })
  public List<ComparableLoadoutDto> listComparableLoadouts(
      @PathVariable UUID shipId, @CurrentUserId UUID userId) {
    return comparisons.comparable(userId, shipId);
  }

  /**
   * Computes the values of the basis. It writes nothing.
   *
   * @param shipId the ship
   * @param request the basis and the loadout on view
   * @param userId the caller, from the token
   * @return the values
   */
  @PostMapping
  @Operation(
      summary = "Compute the values that a loadout on view is compared with.",
      description = "Writes nothing. The weapon assignment on view holds for the basis as well.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The values of the basis."),
    @ApiResponse(
        responseCode = "400",
        description = "LOADOUT_SLOT_NAMED_TWICE, LOADOUT_ITEM_UNKNOWN or a refused quality."),
    @ApiResponse(
        responseCode = "404",
        description = "The caller has no such ship, or no such loadout of its type."),
    @ApiResponse(responseCode = "409", description = "LOADOUT_SHIP_TYPE_CARRIES_NONE.")
  })
  public LoadoutValuesDto computeLoadoutBasis(
      @PathVariable UUID shipId,
      @Valid @RequestBody LoadoutComparisonRequest request,
      @CurrentUserId UUID userId) {
    return comparisons.values(userId, shipId, request);
  }
}
