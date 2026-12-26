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

import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutMarksDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutMarksService;
import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Reads the loadout marks of a page of the caller's ships in one request (REQ-LOADOUT-026). */
@RestController
@RequestMapping("/api/v1/loadouts/marks")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Loadouts", description = "The loadouts a member keeps for the ships of their hangar.")
@SecurityRequirement(name = "bearer-jwt")
public class LoadoutMarksController {

  private final LoadoutMarksService service;

  /**
   * Reads the marks of some of the caller's ships.
   *
   * @param ships the ships, none for the number alone; one the caller does not hold is left out
   * @param userId the caller, from the token
   * @return the marks of the ships that have a loadout, and the number of all the caller's loadouts
   */
  @GetMapping
  @Operation(
      summary = "Read the loadout marks of some of the caller's ships.",
      description =
          "A ship without loadouts, or one the caller does not hold, is left out. Without ships,"
              + " only the number of all loadouts is read.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The marks and the number of all loadouts."),
    @ApiResponse(responseCode = "400", description = "Too many ships are asked for.")
  })
  public LoadoutMarksDto readLoadoutMarks(
      @RequestParam(defaultValue = "") @Size(max = LoadoutMarksService.MAX_SHIPS) List<UUID> ships,
      @CurrentUserId UUID userId) {
    return service.of(userId, ships);
  }
}
