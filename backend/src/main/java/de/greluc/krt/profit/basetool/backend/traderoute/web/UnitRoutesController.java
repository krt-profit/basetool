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
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteContentRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteLabelRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteOpened;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteOpening;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteReach;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteSummary;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteTarget;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves the route lists of the org units (REQ-TRADE-093 to REQ-TRADE-096). A route outside the
 * caller's units answers 404; one the caller reads and may not change answers 403.
 */
@RestController
@RequestMapping("/api/v1/trade-routes/unit")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER','ADMIN')")
@Tag(name = "Trade routes", description = "Trade routes over the commodity terminals.")
@SecurityRequirement(name = "bearer-jwt")
public class UnitRoutesController {

  private final UnitRouteService service;
  private final UnitRouteOpening opening;

  /**
   * Lists the unit routes the caller reads.
   *
   * @param orgUnitId the unit to narrow to, or {@code null} for every unit in the active context
   * @param memberId the caller
   * @return the routes by unit and name
   */
  @GetMapping
  @Operation(
      summary = "List the unit routes of the active context by unit and name.",
      description = "orgUnitId narrows the list to one unit the caller reads.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The unit routes."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(
        responseCode = "403",
        description = "The caller is no member or does not read the named unit's routes."),
    @ApiResponse(responseCode = "404", description = "The route tool is switched off.")
  })
  public List<UnitRouteSummary> listUnitRoutes(
      @RequestParam(required = false) @Nullable UUID orgUnitId, @CurrentUserId UUID memberId) {
    return service.list(memberId, orgUnitId);
  }

  /**
   * Tells how wide the caller reads the units' routes.
   *
   * @return whether the caller reads every unit's routes
   */
  @GetMapping("/reach")
  @Operation(summary = "Tell whether the caller reads the routes of every unit.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The caller's reach."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The route tool is switched off.")
  })
  public UnitRouteReach readUnitRouteReach() {
    return service.reach();
  }

  /**
   * Lists the units the caller may add a route to.
   *
   * @param memberId the caller
   * @return the units by name, each with its count
   */
  @GetMapping("/targets")
  @Operation(summary = "List the units the caller may add routes to, with their counts.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The units."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The route tool is switched off.")
  })
  public List<UnitRouteTarget> listUnitRouteTargets(@CurrentUserId UUID memberId) {
    return service.targets(memberId);
  }

  /**
   * Shows a unit route as it is stored.
   *
   * @param routeId the unit route
   * @param memberId the caller
   * @return the route with its snapshot
   */
  @GetMapping("/{routeId}")
  @Operation(
      summary = "Show a unit route with its snapshot.",
      description = "Starts no job and changes nothing; the route does not count as opened.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The unit route."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such route.")
  })
  public UnitRouteDetail showUnitRoute(@PathVariable UUID routeId, @CurrentUserId UUID memberId) {
    return service.show(memberId, routeId);
  }

  /**
   * Adds a copy of a computed or a saved route to a unit's list.
   *
   * @param request the unit, the route and its label
   * @param memberId the caller
   * @return the unit route
   */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(
      summary = "Add a computed or a saved route to a unit's list.",
      description =
          "The unit gets an independent copy with ship types and without a starting capital. The "
              + "server takes the route from the job or the saved route; a body with more is a "
              + "400.")
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "The unit route."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not add to the unit."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off, the source is gone or the unit is not active."),
    @ApiResponse(
        responseCode = "409",
        description =
            "TRADE_ROUTE_BASE_NOT_USABLE, TRADE_ROUTE_FLIGHT_NOT_PLANNABLE or"
                + " TRADE_ROUTE_UNIT_LIMIT_REACHED."),
    @ApiResponse(responseCode = "429", description = "TRADE_ROUTE_BUDGET_EXCEEDED."),
    @ApiResponse(responseCode = "503", description = "The jobs cannot be read right now.")
  })
  public UnitRouteSummary addUnitRoute(
      @Valid @RequestBody UnitRouteCreateRequest request, @CurrentUserId UUID memberId) {
    return service.add(ownerOf(memberId), request);
  }

  /**
   * Replaces the name and the note of a unit route.
   *
   * @param routeId the unit route
   * @param request the new label and the counter it is based on
   * @param memberId the caller
   * @return the unit route after the change
   */
  @PutMapping("/{routeId}/label")
  @Operation(
      summary = "Change the name and the note of a unit route.",
      description = "Guarded by the route's labelVersion only.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The unit route after the change."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not change the route."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such route."),
    @ApiResponse(responseCode = "409", description = "The labelVersion is stale.")
  })
  public UnitRouteSummary changeUnitRouteLabel(
      @PathVariable UUID routeId,
      @Valid @RequestBody SavedRouteLabelRequest request,
      @CurrentUserId UUID memberId) {
    return service.changeLabel(memberId, routeId, request);
  }

  /**
   * Replaces what a unit route consists of by a computed route.
   *
   * @param routeId the unit route
   * @param request the job's route and the counter the change is based on
   * @param memberId the caller
   * @return the unit route after the change
   */
  @PutMapping("/{routeId}/content")
  @Operation(
      summary = "Replace a unit route's request, stops and snapshot by a computed route.",
      description = "Guarded by the route's contentVersion only.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The unit route after the change."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not change the route."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off, there is no such route or the job has expired."),
    @ApiResponse(
        responseCode = "409",
        description =
            "The contentVersion is stale, TRADE_ROUTE_BASE_NOT_USABLE or"
                + " TRADE_ROUTE_FLIGHT_NOT_PLANNABLE."),
    @ApiResponse(responseCode = "429", description = "TRADE_ROUTE_BUDGET_EXCEEDED."),
    @ApiResponse(responseCode = "503", description = "The jobs cannot be read right now.")
  })
  public UnitRouteSummary replaceUnitRouteContent(
      @PathVariable UUID routeId,
      @Valid @RequestBody SavedRouteContentRequest request,
      @CurrentUserId UUID memberId) {
    return service.replaceContent(ownerOf(memberId), routeId, request);
  }

  /**
   * Opens a unit route: a job plans its cargo on today's data with the caller's stop times.
   *
   * @param routeId the unit route
   * @param memberId the caller
   * @return the unit route and the job
   */
  @PostMapping("/{routeId}/open")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @Operation(
      summary = "Open a unit route: plan its cargo on today's data.",
      description =
          "The job's result names the deviations. The unit route itself never changes by opening.")
  @ApiResponses({
    @ApiResponse(responseCode = "202", description = "The unit route and its job."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such route."),
    @ApiResponse(
        responseCode = "429",
        description = "TRADE_ROUTE_BUDGET_EXCEEDED or TRADE_ROUTE_EDIT_LIMIT_REACHED."),
    @ApiResponse(
        responseCode = "503",
        description = "TRADE_ROUTE_FAST_LANE_BUSY, or the jobs cannot be stored right now.")
  })
  public UnitRouteOpened openUnitRoute(@PathVariable UUID routeId, @CurrentUserId UUID memberId) {
    return opening.open(ownerOf(memberId), routeId);
  }

  /**
   * Deletes a unit route for good.
   *
   * @param routeId the unit route
   * @param contentVersion the counter of the content the caller last saw
   * @param memberId the caller
   */
  @DeleteMapping("/{routeId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Delete a unit route for good.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The route is gone."),
    @ApiResponse(responseCode = "400", description = "The contentVersion is missing."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not delete the route."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such route."),
    @ApiResponse(responseCode = "409", description = "The contentVersion is stale.")
  })
  public void deleteUnitRoute(
      @PathVariable UUID routeId, @RequestParam long contentVersion, @CurrentUserId UUID memberId) {
    service.delete(memberId, routeId, contentVersion);
  }

  private static JobOwner ownerOf(UUID memberId) {
    return new JobOwner(memberId, RouteJobChannel.WEB);
  }
}
