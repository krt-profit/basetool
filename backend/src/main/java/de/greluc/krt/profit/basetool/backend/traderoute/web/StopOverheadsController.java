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

package de.greluc.krt.profit.basetool.backend.traderoute.web;

import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.MemberStopOverheadsService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.StopOverheadsResponse;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.StopOverheadsUpdateRequest;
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
 * The caller's own stop overheads and convoy surcharges (REQ-TRADE-014, REQ-TRADE-027). The owner
 * is always the caller; no endpoint takes a member id.
 */
@RestController
@RequestMapping("/api/v1/trade-routes/stop-overheads")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER','ADMIN')")
@Tag(name = "Trade routes", description = "Trade routes over the commodity terminals.")
@SecurityRequirement(name = "bearer-jwt")
public class StopOverheadsController {

  private final MemberStopOverheadsService service;

  /**
   * Reads the caller's values.
   *
   * @param memberId the caller
   * @return the caller's values beside the defaults
   */
  @GetMapping
  @Operation(summary = "Read the caller's stop overheads and convoy surcharges.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The caller's values and the defaults."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The tool is off.")
  })
  public StopOverheadsResponse readStopOverheads(@CurrentUserId UUID memberId) {
    return service.read(memberId);
  }

  /**
   * Replaces the caller's values.
   *
   * @param request the new values and the version the caller last saw
   * @param memberId the caller
   * @return the stored values with their new version
   */
  @PutMapping
  @Operation(summary = "Replace the caller's stop overheads and convoy surcharges.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Values stored."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The tool is off."),
    @ApiResponse(responseCode = "409", description = "The version is stale.")
  })
  public StopOverheadsResponse replaceStopOverheads(
      @Valid @RequestBody StopOverheadsUpdateRequest request, @CurrentUserId UUID memberId) {
    return service.replace(memberId, request);
  }
}
