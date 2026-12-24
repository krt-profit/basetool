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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutCandidateService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutCandidatesDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutCandidatesRequest;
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

/**
 * Lists what the caller can choose for the slots and the paint of an own ship (REQ-LOADOUT-028).
 */
@RestController
@RequestMapping("/api/v1/loadouts/ships/{shipId}")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Loadouts", description = "The loadouts a member keeps for the ships of their hangar.")
@SecurityRequirement(name = "bearer-jwt")
public class LoadoutCandidateController {

  private final LoadoutCandidateService candidates;

  /**
   * Lists the parts a slot takes, each with its own values. It writes nothing.
   *
   * @param shipId the ship
   * @param request the slot and the slots the member sets, unsaved ones included
   * @param userId the caller, from the token
   * @return the parts a save would accept
   */
  @PostMapping("/candidates")
  @Operation(
      summary = "List the parts a slot of an own ship takes, each with its own values.",
      description = "Writes nothing. A part the fit rule refuses or that is retired is left out.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The parts; none for a fixed slot."),
    @ApiResponse(
        responseCode = "400",
        description =
            "LOADOUT_SLOT_NOT_SETTABLE, LOADOUT_SLOT_NAMED_TWICE, LOADOUT_ITEM_UNKNOWN or a"
                + " refused quality."),
    @ApiResponse(responseCode = "404", description = "The caller has no such ship."),
    @ApiResponse(responseCode = "409", description = "LOADOUT_SHIP_TYPE_CARRIES_NONE.")
  })
  public LoadoutCandidatesDto listLoadoutCandidates(
      @PathVariable UUID shipId,
      @Valid @RequestBody LoadoutCandidatesRequest request,
      @CurrentUserId UUID userId) {
    return candidates.candidates(userId, shipId, request);
  }

  /**
   * Lists the paints of the ship's type.
   *
   * @param shipId the ship
   * @param userId the caller, from the token
   * @return the paints by name
   */
  @GetMapping("/paints")
  @Operation(summary = "List the paints of an own ship's type.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The paints a loadout can take."),
    @ApiResponse(responseCode = "404", description = "The caller has no such ship.")
  })
  public List<LoadoutPartDto> listLoadoutPaints(
      @PathVariable UUID shipId, @CurrentUserId UUID userId) {
    return candidates.paints(userId, shipId);
  }
}
