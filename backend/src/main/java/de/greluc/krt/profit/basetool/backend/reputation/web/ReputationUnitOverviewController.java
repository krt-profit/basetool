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

package de.greluc.krt.profit.basetool.backend.reputation.web;

import de.greluc.krt.profit.basetool.backend.reputation.internal.ReputationUnitOverviewResponse;
import de.greluc.krt.profit.basetool.backend.reputation.internal.ReputationUnitOverviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The unit reputation overview: who in the caller's org units holds which standing (REQ-REP-007).
 * Every signed-in member may read it; the service narrows it to the caller's reach.
 */
@RestController
@RequestMapping("/api/v1/reputation/units")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Reputation", description = "The standings a member records per faction and scope.")
@SecurityRequirement(name = "bearer-jwt")
public class ReputationUnitOverviewController {

  private final ReputationUnitOverviewService service;

  /**
   * Lists the factions and scopes somebody in the caller's reach holds a standing in, with each
   * step's holders.
   *
   * @return the overview
   */
  @GetMapping("/overview")
  @Operation(summary = "List who in the caller's org units holds which standing.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The factions, scopes and holders."),
    @ApiResponse(responseCode = "401", description = "Authentication required.")
  })
  public @NotNull ReputationUnitOverviewResponse viewUnitReputation() {
    return service.overview();
  }
}
