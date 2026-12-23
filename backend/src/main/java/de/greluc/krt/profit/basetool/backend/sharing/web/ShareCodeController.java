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

package de.greluc.krt.profit.basetool.backend.sharing.web;

import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareLookup;
import de.greluc.krt.profit.basetool.backend.sharing.internal.ShareLookupDto;
import de.greluc.krt.profit.basetool.backend.sharing.internal.ShareLookupRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tells any signed-in member what a share code opens (REQ-TRADE-090). The code travels in the body
 * only, never in a path or a query string (REQ-TRADE-088).
 */
@RestController
@RequestMapping("/api/v1/share-codes")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Share codes", description = "The codes that open shared loadouts and routes.")
@SecurityRequirement(name = "bearer-jwt")
public class ShareCodeController {

  private final ShareLookup lookup;

  /**
   * Resolves a code to the kind of share it opens.
   *
   * @param request the code as typed
   * @param userId the caller, from the token
   * @return the kind and the code in the form its links carry
   */
  @PostMapping("/lookup")
  @Operation(
      summary = "Tell what a share code opens.",
      description = "Every call costs one token of the member's budget for lookups.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The kind of share and its code."),
    @ApiResponse(
        responseCode = "404",
        description = "No share runs under the code; a malformed code answers the same."),
    @ApiResponse(
        responseCode = "429",
        description = "The budget is spent; Retry-After says when it is back.")
  })
  public ShareLookupDto lookUpShareCode(
      @Valid @RequestBody ShareLookupRequest request, @CurrentUserId UUID userId) {
    return ShareLookupDto.of(lookup.open(request.code(), userId));
  }
}
