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

package de.greluc.krt.profit.basetool.frontend.traderoute.client;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRouteContentRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRouteCreateRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRouteDetail;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRouteOrderRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRoutePlanRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRouteSearchRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRoutesResponse;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.OperationMissionRoutesDto;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RouteJob;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteLabelRequest;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/** Reads and changes the trade routes of a mission at the backend (REQ-TRADE-097). */
@Service
@RequiredArgsConstructor
public class MissionRouteBackendClient {

  private static final String ROUTES = "/api/v1/missions/{missionId}/trade-routes";
  private static final String ROUTE = ROUTES + "/{routeId}";

  private static final ParameterizedTypeReference<List<OperationMissionRoutesDto>>
      OPERATION_ROUTES = new ParameterizedTypeReference<>() {};

  /** Sends every call through the one filter chain and error mapping. */
  private final BackendApiClient backendApiClient;

  /**
   * Lists the routes of an operation's missions.
   *
   * @param operationId the operation
   * @return the missions that hold routes
   */
  public List<OperationMissionRoutesDto> ofOperation(@NotNull UUID operationId) {
    return backendApiClient.get(
        "/api/v1/operations/{operationId}/trade-routes", OPERATION_ROUTES, operationId);
  }

  /**
   * Lists the routes of a mission.
   *
   * @param missionId the mission
   * @return the routes in their order, the units and their chains
   */
  public MissionRoutesResponse list(@NotNull UUID missionId) {
    return backendApiClient.get(ROUTES, MissionRoutesResponse.class, missionId);
  }

  /**
   * Reads a route with its stored plan.
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the route
   */
  public MissionRouteDetail read(@NotNull UUID missionId, @NotNull UUID routeId) {
    return backendApiClient.get(ROUTE, MissionRouteDetail.class, missionId, routeId);
  }

  /**
   * Pulls a copy of a route into the mission.
   *
   * @param missionId the mission
   * @param request the source, the label and the version of the order
   * @return the mission's routes
   */
  public MissionRoutesResponse add(
      @NotNull UUID missionId, @NotNull MissionRouteCreateRequest request) {
    return backendApiClient.post(ROUTES, request, MissionRoutesResponse.class, missionId);
  }

  /**
   * Sets the order of the mission's routes.
   *
   * @param missionId the mission
   * @param request the new order and the version it is based on
   * @return the mission's routes
   */
  public MissionRoutesResponse reorder(
      @NotNull UUID missionId, @NotNull MissionRouteOrderRequest request) {
    return backendApiClient.put(ROUTES + "/order", request, MissionRoutesResponse.class, missionId);
  }

  /**
   * Changes the name and the note of a route.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param request the name, the note and the version the page last saw
   * @return the changed route
   */
  public MissionRouteDetail relabel(
      @NotNull UUID missionId, @NotNull UUID routeId, @NotNull SavedRouteLabelRequest request) {
    return backendApiClient.put(
        ROUTE + "/label", request, MissionRouteDetail.class, missionId, routeId);
  }

  /**
   * Replaces the stored plan of a route by a job result.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param request the job result, its fleet and the version the page last saw
   * @return the changed route
   */
  public MissionRouteDetail replaceContent(
      @NotNull UUID missionId, @NotNull UUID routeId, @NotNull MissionRouteContentRequest request) {
    return backendApiClient.put(
        ROUTE + "/content", request, MissionRouteDetail.class, missionId, routeId);
  }

  /**
   * Takes a route out of the mission.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param routesVersion the version of the order the page last saw
   * @return the routes that are left
   */
  public MissionRoutesResponse remove(
      @NotNull UUID missionId, @NotNull UUID routeId, long routesVersion) {
    return backendApiClient.delete(
        ROUTE + "?routesVersion={routesVersion}",
        MissionRoutesResponse.class,
        missionId,
        routeId,
        routesVersion);
  }

  /**
   * Opens a route: a job plans its cargo anew for today's fleet.
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the job
   */
  public RouteJob open(@NotNull UUID missionId, @NotNull UUID routeId) {
    return backendApiClient.post(ROUTE + "/open", null, RouteJob.class, missionId, routeId);
  }

  /**
   * Plans a copy of a route the member can save, share or edit.
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the job
   */
  public RouteJob copy(@NotNull UUID missionId, @NotNull UUID routeId) {
    return backendApiClient.post(ROUTE + "/copy", null, RouteJob.class, missionId, routeId);
  }

  /**
   * Plans a route's cargo for another fleet or with other stop times.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param request the fleet and the stop times
   * @return the job
   */
  public RouteJob plan(
      @NotNull UUID missionId, @NotNull UUID routeId, @NotNull MissionRoutePlanRequest request) {
    return backendApiClient.post(ROUTE + "/plan", request, RouteJob.class, missionId, routeId);
  }

  /**
   * Searches the best routes for a fleet of the mission.
   *
   * @param missionId the mission
   * @param request the fleet and the route whose request counts
   * @return the job
   */
  public RouteJob search(@NotNull UUID missionId, @NotNull MissionRouteSearchRequest request) {
    return backendApiClient.post(ROUTES + "/search", request, RouteJob.class, missionId);
  }
}
