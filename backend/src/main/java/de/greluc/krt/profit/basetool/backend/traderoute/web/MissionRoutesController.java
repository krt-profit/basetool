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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRouteContentRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRouteDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRouteOrderRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRoutePlanRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRouteSearchRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRouteViews;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRoutesResponse;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteLabelRequest;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves the trade routes of a mission (REQ-TRADE-097 to REQ-TRADE-106). Whoever sees the mission
 * reads them, whoever manages it changes them.
 */
@RestController
@RequestMapping("/api/v1/missions/{missionId}/trade-routes")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER','ADMIN')")
@Tag(name = "Trade routes", description = "Trade routes over the commodity terminals.")
@SecurityRequirement(name = "bearer-jwt")
public class MissionRoutesController {

  private final MissionRouteService service;
  private final MissionRouteViews views;
  private final MissionRouteJobs jobs;

  /**
   * Lists a mission's routes.
   *
   * @param missionId the mission
   * @return the routes in their order, the units and the route chains
   */
  @GetMapping
  @Operation(
      summary = "List a mission's trade routes in their order.",
      description = "With the units a fleet can take and what each unit flies in turn.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The mission's routes."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not see the mission."),
    @ApiResponse(responseCode = "404", description = "The route tool is switched off.")
  })
  public MissionRoutesResponse listMissionRoutes(@PathVariable UUID missionId) {
    return views.list(missionId);
  }

  /**
   * Shows a mission route with its stored plan.
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the route
   */
  @GetMapping("/{routeId}")
  @Operation(summary = "Show a mission route with its stored plan.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The route and its plan."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not see the mission."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such route.")
  })
  public MissionRouteDetail getMissionRoute(
      @PathVariable UUID missionId, @PathVariable UUID routeId) {
    return views.read(missionId, routeId);
  }

  /**
   * Pulls a copy of a route into the mission.
   *
   * @param missionId the mission
   * @param request the source, the label and the counter of the order
   * @param memberId the caller
   * @return the mission's routes with the new one at the end
   */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(
      summary = "Pull a copy of a route into a mission.",
      description =
          "From a computed, a saved, a unit or a shared route. Hangar ships become their types. "
              + "Only a computed route added with the units that fly it keeps starting capitals. "
              + "Guarded by routesVersion.")
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "The mission's routes."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not manage the mission."),
    @ApiResponse(responseCode = "404", description = "The tool is off or the source is gone."),
    @ApiResponse(
        responseCode = "409",
        description =
            "The routesVersion is stale, TRADE_ROUTE_MISSION_FINISHED, "
                + "TRADE_ROUTE_MISSION_LIMIT_REACHED, TRADE_ROUTE_FLEET_CHANGED or "
                + "TRADE_ROUTE_BASE_NOT_USABLE."),
    @ApiResponse(responseCode = "429", description = "Too many share codes were opened."),
    @ApiResponse(responseCode = "503", description = "The jobs cannot be read right now.")
  })
  public MissionRoutesResponse addMissionRoute(
      @PathVariable UUID missionId,
      @Valid @RequestBody MissionRouteCreateRequest request,
      @CurrentUserId UUID memberId) {
    service.add(ownerOf(memberId), missionId, request);
    return views.list(missionId);
  }

  /**
   * Sets the order of the mission's routes.
   *
   * @param missionId the mission
   * @param request every route in its new place and the counter of the order
   * @return the mission's routes in the new order
   */
  @PutMapping("/order")
  @Operation(
      summary = "Set the order of a mission's routes.",
      description = "Guarded by routesVersion only.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The mission's routes."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not manage the mission."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off or the order does not name each route."),
    @ApiResponse(responseCode = "409", description = "The routesVersion is stale.")
  })
  public MissionRoutesResponse reorderMissionRoutes(
      @PathVariable UUID missionId, @Valid @RequestBody MissionRouteOrderRequest request) {
    service.reorder(missionId, request);
    return views.list(missionId);
  }

  /**
   * Replaces the name and the note of a mission route.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param request the new label and the counter it is based on
   * @return the route after the change
   */
  @PutMapping("/{routeId}/label")
  @Operation(
      summary = "Change the name and the note of a mission route.",
      description = "Guarded by the route's labelVersion only.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The route after the change."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not manage the mission."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such route."),
    @ApiResponse(responseCode = "409", description = "The labelVersion is stale.")
  })
  public MissionRouteDetail changeMissionRouteLabel(
      @PathVariable UUID missionId,
      @PathVariable UUID routeId,
      @Valid @RequestBody SavedRouteLabelRequest request) {
    service.changeLabel(missionId, routeId, request);
    return views.read(missionId, routeId);
  }

  /**
   * Replaces the stored plan of a mission route by a computed route.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param request the job's route, its fleet and the counter the change is based on
   * @param memberId the caller
   * @return the route after the change
   */
  @PutMapping("/{routeId}/content")
  @Operation(
      summary = "Replace a mission route's stored plan by a computed or its flown route.",
      description =
          "Guarded by the route's contentVersion only. The fleet's registered participants are "
              + "told.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The route after the change."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not manage the mission."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off, there is no such route or the job has expired."),
    @ApiResponse(
        responseCode = "409",
        description =
            "The contentVersion is stale, TRADE_ROUTE_MISSION_FINISHED, "
                + "TRADE_ROUTE_FLEET_CHANGED, TRADE_ROUTE_FLIGHT_NOT_PLANNABLE or "
                + "TRADE_ROUTE_BASE_NOT_USABLE."),
    @ApiResponse(responseCode = "429", description = "TRADE_ROUTE_BUDGET_EXCEEDED."),
    @ApiResponse(responseCode = "503", description = "The jobs cannot be read right now.")
  })
  public MissionRouteDetail replaceMissionRouteContent(
      @PathVariable UUID missionId,
      @PathVariable UUID routeId,
      @Valid @RequestBody MissionRouteContentRequest request,
      @CurrentUserId UUID memberId) {
    service.replaceContent(ownerOf(memberId), missionId, routeId, request);
    return views.read(missionId, routeId);
  }

  /**
   * Takes a route out of the mission for good.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param routesVersion the counter of the order the caller last saw
   * @return the routes that are left
   */
  @DeleteMapping("/{routeId}")
  @Operation(
      summary = "Take a route out of a mission for good.",
      description = "Guarded by routesVersion.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The routes that are left."),
    @ApiResponse(responseCode = "400", description = "The routesVersion is missing."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not manage the mission."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such route."),
    @ApiResponse(
        responseCode = "409",
        description = "The routesVersion is stale, or the route's fleet flies it.")
  })
  public MissionRoutesResponse removeMissionRoute(
      @PathVariable UUID missionId, @PathVariable UUID routeId, @RequestParam long routesVersion) {
    service.remove(missionId, routeId, routesVersion);
    return views.list(missionId);
  }

  /**
   * Opens a mission route: a job plans its cargo on today's data for today's fleet.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param memberId the caller
   * @return the job
   */
  @PostMapping("/{routeId}/open")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @Operation(
      summary = "Open a mission route: plan its cargo on today's data.",
      description =
          "The job's result names the deviations; the stored plan never changes by opening. A "
              + "caller who may not see the loadouts gets a CHECK job, which nothing starts from.")
  @ApiResponses({
    @ApiResponse(responseCode = "202", description = "The job."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not see the mission."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such route."),
    @ApiResponse(responseCode = "409", description = "TRADE_ROUTE_MISSION_FINISHED."),
    @ApiResponse(
        responseCode = "429",
        description = "TRADE_ROUTE_BUDGET_EXCEEDED or TRADE_ROUTE_EDIT_LIMIT_REACHED."),
    @ApiResponse(
        responseCode = "503",
        description = "TRADE_ROUTE_FAST_LANE_BUSY, or the jobs cannot be stored right now.")
  })
  public RouteJob openMissionRoute(
      @PathVariable UUID missionId, @PathVariable UUID routeId, @CurrentUserId UUID memberId) {
    return jobs.open(ownerOf(memberId), missionId, routeId);
  }

  /**
   * Plans a mission route so that the caller can make a route of their own from it.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param memberId the caller
   * @return the job
   */
  @PostMapping("/{routeId}/copy")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @Operation(
      summary = "Plan a copy of a mission route the caller can save, share or edit.",
      description =
          "It holds ship types only. For a caller who may not see the loadouts, each fleet ship "
              + "flies its type's own drive.")
  @ApiResponses({
    @ApiResponse(responseCode = "202", description = "The job."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not see the mission."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such route."),
    @ApiResponse(
        responseCode = "429",
        description = "TRADE_ROUTE_BUDGET_EXCEEDED or TRADE_ROUTE_EDIT_LIMIT_REACHED."),
    @ApiResponse(
        responseCode = "503",
        description = "TRADE_ROUTE_FAST_LANE_BUSY, or the jobs cannot be stored right now.")
  })
  public RouteJob copyMissionRoute(
      @PathVariable UUID missionId, @PathVariable UUID routeId, @CurrentUserId UUID memberId) {
    return jobs.copy(ownerOf(memberId), missionId, routeId);
  }

  /**
   * Plans a mission route with another fleet or other stop times and stores nothing.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param request the fleet and the stop times
   * @param memberId the caller
   * @return the job
   */
  @PostMapping("/{routeId}/plan")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @Operation(
      summary = "Plan a mission route's cargo for another fleet or with other stop times.",
      description = "The result replaces the stored plan only through the content endpoint.")
  @ApiResponses({
    @ApiResponse(responseCode = "202", description = "The job."),
    @ApiResponse(responseCode = "400", description = "Validation failed or a unit cannot join."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not manage the mission."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such route."),
    @ApiResponse(responseCode = "409", description = "TRADE_ROUTE_MISSION_FINISHED."),
    @ApiResponse(
        responseCode = "429",
        description = "TRADE_ROUTE_BUDGET_EXCEEDED or TRADE_ROUTE_EDIT_LIMIT_REACHED."),
    @ApiResponse(
        responseCode = "503",
        description = "TRADE_ROUTE_FAST_LANE_BUSY, or the jobs cannot be stored right now.")
  })
  public RouteJob planMissionRoute(
      @PathVariable UUID missionId,
      @PathVariable UUID routeId,
      @Valid @RequestBody MissionRoutePlanRequest request,
      @CurrentUserId UUID memberId) {
    return jobs.plan(ownerOf(memberId), missionId, routeId, request);
  }

  /**
   * Searches the best routes for a fleet of the mission and stores nothing.
   *
   * @param missionId the mission
   * @param request the fleet and the route whose request counts
   * @param memberId the caller
   * @return the job
   */
  @PostMapping("/search")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @Operation(
      summary = "Search the best routes for a fleet of the mission.",
      description =
          "With the request of a mission route or a fresh form's. It replaces the caller's older "
              + "search.")
  @ApiResponses({
    @ApiResponse(responseCode = "202", description = "The job."),
    @ApiResponse(responseCode = "400", description = "Validation failed or a unit cannot join."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not manage the mission."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such route."),
    @ApiResponse(responseCode = "409", description = "TRADE_ROUTE_MISSION_FINISHED."),
    @ApiResponse(responseCode = "429", description = "TRADE_ROUTE_BUDGET_EXCEEDED."),
    @ApiResponse(
        responseCode = "503",
        description = "The search lane has no room, or the jobs cannot be stored right now.")
  })
  public RouteJob searchMissionRoute(
      @PathVariable UUID missionId,
      @Valid @RequestBody MissionRouteSearchRequest request,
      @CurrentUserId UUID memberId) {
    return jobs.search(ownerOf(memberId), missionId, request);
  }

  private static JobOwner ownerOf(UUID memberId) {
    return new JobOwner(memberId, RouteJobChannel.WEB);
  }
}
