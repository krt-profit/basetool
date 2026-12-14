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

import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationEntryDto;
import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationResponse;
import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationService;
import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationSetRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for the caller's own standings (REQ-REP-002). The member always comes from the
 * token, never from the request.
 */
@RestController
@RequestMapping("/api/v1/reputation/me")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Reputation", description = "The standings a member records per faction and scope.")
@SecurityRequirement(name = "bearer-jwt")
public class MemberReputationController {

  private final MemberReputationService service;

  /**
   * Lists every faction the caller may record a standing for, with the caller's standings.
   *
   * @param userId the caller, from the token
   * @return the factions with the caller's standings
   */
  @GetMapping
  @Operation(summary = "List the factions, scopes and ladders with the caller's standings.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The factions and the caller's standings."),
    @ApiResponse(responseCode = "401", description = "Authentication required.")
  })
  public MemberReputationResponse viewOwnReputation(@CurrentUserId UUID userId) {
    return service.view(userId);
  }

  /**
   * Sets the caller's standing in one scope of one faction.
   *
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @param request the standing and the version the caller last saw
   * @param userId the caller, from the token
   * @return the stored standing
   */
  @PutMapping("/factions/{factionId}/scopes/{scopeId}")
  @Operation(summary = "Set the caller's standing in one scope of one faction.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The stored standing."),
    @ApiResponse(responseCode = "400", description = "The standing is not on the scope's ladder."),
    @ApiResponse(responseCode = "404", description = "The faction or the scope is not shown."),
    @ApiResponse(responseCode = "409", description = "The standing changed since it was read.")
  })
  public MemberReputationEntryDto setOwnStanding(
      @PathVariable UUID factionId,
      @PathVariable UUID scopeId,
      @Valid @RequestBody MemberReputationSetRequest request,
      @CurrentUserId UUID userId) {
    return service.set(userId, factionId, scopeId, request);
  }

  /**
   * Clears the caller's standing in one scope of one faction.
   *
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @param version the version of the standing the caller last saw
   * @param userId the caller, from the token
   */
  @DeleteMapping("/factions/{factionId}/scopes/{scopeId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Clear the caller's standing in one scope of one faction.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The standing was cleared."),
    @ApiResponse(responseCode = "409", description = "The standing is gone or changed.")
  })
  public void clearOwnStanding(
      @PathVariable UUID factionId,
      @PathVariable UUID scopeId,
      @RequestParam long version,
      @CurrentUserId UUID userId) {
    service.clear(userId, factionId, scopeId, version);
  }
}
