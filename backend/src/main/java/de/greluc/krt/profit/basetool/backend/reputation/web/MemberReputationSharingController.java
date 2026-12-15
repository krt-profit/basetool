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
import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationSharingDto;
import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationSharingRequest;
import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationSharings;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The caller's opt-in to show their standings to every org unit (REQ-REP-008), the profile's
 * toggle. The member always comes from the token, so a caller only ever reads or sets their own.
 */
@RestController
@RequestMapping("/api/v1/reputation/me/sharing")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Reputation", description = "The standings a member records per faction and scope.")
@SecurityRequirement(name = "bearer-jwt")
public class MemberReputationSharingController {

  private final MemberReputationSharings sharings;

  /**
   * Reads whether the caller shows their standings to every org unit.
   *
   * @param userId the caller, from the token
   * @return the opt-in and the version to echo back
   */
  @GetMapping
  @Operation(summary = "Read whether the caller shows their standings to every org unit.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The opt-in and its version."),
    @ApiResponse(responseCode = "401", description = "Authentication required.")
  })
  public MemberReputationSharingDto viewOwnSharing(@CurrentUserId UUID userId) {
    return sharings.view(userId);
  }

  /**
   * Sets whether the caller shows their standings to every org unit.
   *
   * @param request the new value and the version the caller last read
   * @param userId the caller, from the token
   * @return the stored opt-in and its version
   */
  @PutMapping
  @Operation(summary = "Set whether the caller shows their standings to every org unit.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The stored opt-in and its version."),
    @ApiResponse(responseCode = "400", description = "The value or the version is missing."),
    @ApiResponse(responseCode = "409", description = "The opt-in changed since it was read.")
  })
  public MemberReputationSharingDto setOwnSharing(
      @Valid @RequestBody MemberReputationSharingRequest request, @CurrentUserId UUID userId) {
    return sharings.update(userId, request);
  }
}
