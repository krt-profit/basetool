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

import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutShareDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutShareService;
import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints with which a member shares an own loadout by code (REQ-LOADOUT-037). Another
 * member's loadout answers 404.
 */
@RestController
@RequestMapping("/api/v1/loadouts/{loadoutId}/share")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Loadouts", description = "The loadouts a member keeps for the ships of their hangar.")
@SecurityRequirement(name = "bearer-jwt")
public class LoadoutShareController {

  private final LoadoutShareService service;

  /**
   * Shares a loadout of the caller.
   *
   * @param loadoutId the loadout
   * @param userId the caller, from the token
   * @return the running share
   */
  @PutMapping
  @Operation(
      summary = "Share one of the caller's loadouts by code.",
      description = "A loadout that is shared already keeps its code.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The loadout and its code."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout."),
    @ApiResponse(
        responseCode = "409",
        description = "SHARING_BANNED or LOADOUT_SHIP_TYPE_CARRIES_NONE.")
  })
  public LoadoutShareDto shareLoadout(@PathVariable UUID loadoutId, @CurrentUserId UUID userId) {
    return service.share(userId, loadoutId);
  }

  /**
   * Ends the share of a loadout of the caller.
   *
   * @param loadoutId the loadout
   * @param userId the caller, from the token
   */
  @DeleteMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
      summary = "End the share of one of the caller's loadouts.",
      description = "The code opens nothing from then on and is never used again.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The loadout is not shared."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout.")
  })
  public void endLoadoutShare(@PathVariable UUID loadoutId, @CurrentUserId UUID userId) {
    service.end(userId, loadoutId);
  }
}
