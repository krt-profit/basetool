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

import de.greluc.krt.profit.basetool.backend.kernel.Roles;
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

/** REST endpoints through which an admin reads and edits a member's standings (REQ-REP-003). */
@RestController
@RequestMapping("/api/v1/reputation/admin/users/{userId}")
@RequiredArgsConstructor
@PreAuthorize(Roles.HAS_ROLE_ADMIN)
@Tag(name = "Reputation (Admin)", description = "An admin's view and edit of members' standings.")
@SecurityRequirement(name = "bearer-jwt")
public class AdminMemberReputationController {

  private final MemberReputationService service;

  /**
   * Lists every faction a member may record a standing for, with the member's standings.
   *
   * @param userId the member's {@code app_user.id}
   * @return the factions with the member's standings
   */
  @GetMapping
  @Operation(summary = "List the factions, scopes and ladders with a member's standings.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The factions and the member's standings."),
    @ApiResponse(responseCode = "403", description = "Caller is not an administrator.")
  })
  public MemberReputationResponse viewMemberReputation(@PathVariable UUID userId) {
    return service.view(userId);
  }

  /**
   * Sets a member's standing in one scope of one faction.
   *
   * @param userId the member's {@code app_user.id}
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @param request the standing and the version the admin last saw
   * @return the stored standing
   */
  @PutMapping("/factions/{factionId}/scopes/{scopeId}")
  @Operation(summary = "Set a member's standing in one scope of one faction.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The stored standing."),
    @ApiResponse(responseCode = "400", description = "The standing is not on the scope's ladder."),
    @ApiResponse(responseCode = "403", description = "Caller is not an administrator."),
    @ApiResponse(responseCode = "404", description = "The faction or the scope is not shown."),
    @ApiResponse(responseCode = "409", description = "The standing changed since it was read.")
  })
  public MemberReputationEntryDto setMemberStanding(
      @PathVariable UUID userId,
      @PathVariable UUID factionId,
      @PathVariable UUID scopeId,
      @Valid @RequestBody MemberReputationSetRequest request) {
    return service.set(userId, factionId, scopeId, request);
  }

  /**
   * Clears a member's standing in one scope of one faction.
   *
   * @param userId the member's {@code app_user.id}
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @param version the version of the standing the admin last saw
   */
  @DeleteMapping("/factions/{factionId}/scopes/{scopeId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Clear a member's standing in one scope of one faction.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The standing was cleared."),
    @ApiResponse(responseCode = "403", description = "Caller is not an administrator."),
    @ApiResponse(responseCode = "409", description = "The standing is gone or changed.")
  })
  public void clearMemberStanding(
      @PathVariable UUID userId,
      @PathVariable UUID factionId,
      @PathVariable UUID scopeId,
      @RequestParam long version) {
    service.clear(userId, factionId, scopeId, version);
  }
}
