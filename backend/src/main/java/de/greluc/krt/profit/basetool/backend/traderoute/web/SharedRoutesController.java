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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteOpenRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteOpened;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteOpening;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteSummary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Shares the caller's routes by code and opens those of others (REQ-TRADE-087 to REQ-TRADE-092). A
 * code travels in a request body only.
 */
@RestController
@RequestMapping("/api/v1/trade-routes/shared")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER','ADMIN')")
@Tag(name = "Trade routes", description = "Trade routes over the commodity terminals.")
@SecurityRequirement(name = "bearer-jwt")
public class SharedRoutesController {

  private final SharedRouteService service;
  private final SharedRouteOpening opening;

  /**
   * Lists the routes the caller shares.
   *
   * @param memberId the caller
   * @return the shares, the newest first
   */
  @GetMapping
  @Operation(summary = "List the routes the caller shares with their codes, newest first.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The shares."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The route tool is switched off.")
  })
  public List<SharedRouteSummary> listSharedRoutes(@CurrentUserId UUID memberId) {
    return service.list(memberId);
  }

  /**
   * Shares a frozen copy of a computed or a saved route.
   *
   * @param request the route and the name recipients read
   * @param memberId the caller
   * @return the share with its code
   */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(
      summary = "Share a frozen copy of a route.",
      description =
          "Ships travel as types with their effective values, no member data does. Every call makes"
              + " a new copy with a new code; a body with more than the route and its name is a"
              + " 400.")
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "The share and its code."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off, there is no such saved route or the job has expired."),
    @ApiResponse(
        responseCode = "409",
        description = "TRADE_ROUTE_BASE_NOT_USABLE or SHARING_BANNED."),
    @ApiResponse(responseCode = "503", description = "The jobs cannot be read right now.")
  })
  public SharedRouteSummary shareRoute(
      @Valid @RequestBody SharedRouteCreateRequest request, @CurrentUserId UUID memberId) {
    return service.share(ownerOf(memberId), request);
  }

  /**
   * Opens a shared route by its code: a job plans its cargo on today's data for the caller.
   *
   * @param request the code as typed
   * @param memberId the caller
   * @return the route's name and the job
   */
  @PostMapping("/open")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @Operation(
      summary = "Open a shared route by its code: plan its cargo on today's data.",
      description =
          "Counts with the caller's stop overheads; the job's result names the deviations. Nothing "
              + "stored changes. Every call costs one of the member's lookups.")
  @ApiResponses({
    @ApiResponse(responseCode = "202", description = "The route's name and its job."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off or the code opens no route; the answers do not differ."),
    @ApiResponse(
        responseCode = "429",
        description =
            "The lookups are used up, TRADE_ROUTE_BUDGET_EXCEEDED or "
                + "TRADE_ROUTE_EDIT_LIMIT_REACHED."),
    @ApiResponse(
        responseCode = "503",
        description = "TRADE_ROUTE_FAST_LANE_BUSY, or the jobs cannot be stored right now.")
  })
  public SharedRouteOpened openSharedRoute(
      @Valid @RequestBody SharedRouteOpenRequest request, @CurrentUserId UUID memberId) {
    return opening.open(ownerOf(memberId), request.code());
  }

  /**
   * Ends one of the caller's shares; its code opens nothing from then on.
   *
   * @param routeId the shared route
   * @param memberId the caller
   */
  @DeleteMapping("/{routeId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "End a share for good.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The share is gone."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such share.")
  })
  public void revokeSharedRoute(@PathVariable UUID routeId, @CurrentUserId UUID memberId) {
    service.revoke(memberId, routeId);
  }

  private static JobOwner ownerOf(UUID memberId) {
    return new JobOwner(memberId, RouteJobChannel.WEB);
  }
}
