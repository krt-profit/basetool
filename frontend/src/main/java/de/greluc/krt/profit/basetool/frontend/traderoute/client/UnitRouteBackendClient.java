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
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteContentRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteLabelRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.UnitRouteCreateRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.UnitRouteDetail;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.UnitRouteOpened;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.UnitRouteReach;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.UnitRouteSummary;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.UnitRouteTarget;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/** Typed backend client of the units' routes, over {@link BackendApiClient}. */
@Service
@RequiredArgsConstructor
public class UnitRouteBackendClient {

  private static final String ROUTES = "/api/v1/trade-routes/unit";
  private static final String ROUTE = ROUTES + "/{routeId}";

  private static final ParameterizedTypeReference<List<UnitRouteSummary>> ROUTE_LIST =
      new ParameterizedTypeReference<>() {};
  private static final ParameterizedTypeReference<List<UnitRouteTarget>> TARGET_LIST =
      new ParameterizedTypeReference<>() {};

  /** Sends every call through the one filter chain and error mapping. */
  private final BackendApiClient backendApiClient;

  /**
   * Lists the unit routes of the active context.
   *
   * @return the routes by unit and name
   */
  @NotNull
  public List<UnitRouteSummary> list() {
    List<UnitRouteSummary> routes = backendApiClient.get(ROUTES, ROUTE_LIST);
    return routes == null ? List.of() : routes;
  }

  /**
   * Lists the routes of one unit.
   *
   * @param unitId the unit
   * @return the routes by name
   */
  @NotNull
  public List<UnitRouteSummary> list(@NotNull UUID unitId) {
    List<UnitRouteSummary> routes =
        backendApiClient.get(ROUTES + "?orgUnitId={unitId}", ROUTE_LIST, unitId);
    return routes == null ? List.of() : routes;
  }

  /**
   * Tells whether the member reads the routes of every unit.
   *
   * @return {@code false} as well when the backend gives no answer
   */
  public boolean readsEveryUnit() {
    UnitRouteReach reach = backendApiClient.get(ROUTES + "/reach", UnitRouteReach.class);
    return reach != null && reach.everyUnit();
  }

  /**
   * Lists the units the member may add a route to.
   *
   * @return the units by name, each with its count
   */
  @NotNull
  public List<UnitRouteTarget> targets() {
    List<UnitRouteTarget> targets = backendApiClient.get(ROUTES + "/targets", TARGET_LIST);
    return targets == null ? List.of() : targets;
  }

  /**
   * Reads a unit route as it is stored; no job starts.
   *
   * @param routeId the route
   * @return the route with its snapshot
   */
  public UnitRouteDetail read(@NotNull UUID routeId) {
    return backendApiClient.get(ROUTE, UnitRouteDetail.class, routeId);
  }

  /**
   * Adds a copy of a route to a unit's list.
   *
   * @param request the unit, the route and its label
   * @return the unit route
   */
  public UnitRouteSummary add(@NotNull UnitRouteCreateRequest request) {
    return backendApiClient.post(ROUTES, request, UnitRouteSummary.class);
  }

  /**
   * Changes the name and the note of a unit route.
   *
   * @param routeId the route
   * @param request the name, the note and the version the page last saw
   * @return the changed route
   */
  public UnitRouteSummary relabel(@NotNull UUID routeId, @NotNull SavedRouteLabelRequest request) {
    return backendApiClient.put(ROUTE + "/label", request, UnitRouteSummary.class, routeId);
  }

  /**
   * Replaces the content of a unit route by a job result.
   *
   * @param routeId the route
   * @param request the job result and the version the page last saw
   * @return the changed route
   */
  public UnitRouteSummary replaceContent(
      @NotNull UUID routeId, @NotNull SavedRouteContentRequest request) {
    return backendApiClient.put(ROUTE + "/content", request, UnitRouteSummary.class, routeId);
  }

  /**
   * Opens a unit route: a job plans its cargo anew with the member's stop times.
   *
   * @param routeId the route
   * @return the route and the job
   */
  public UnitRouteOpened open(@NotNull UUID routeId) {
    return backendApiClient.post(ROUTE + "/open", null, UnitRouteOpened.class, routeId);
  }

  /**
   * Deletes a unit route.
   *
   * @param routeId the route
   * @param contentVersion the version the page last saw
   */
  public void delete(@NotNull UUID routeId, long contentVersion) {
    backendApiClient.delete(
        ROUTE + "?contentVersion={contentVersion}", Void.class, routeId, contentVersion);
  }
}
