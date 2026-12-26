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
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteDetail;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteLabelRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteOpened;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteSummary;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SharedRouteCreateRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SharedRouteOpenRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SharedRouteOpened;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SharedRouteSummary;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/** Typed backend client of the saved and the shared routes, over {@link BackendApiClient}. */
@Service
@RequiredArgsConstructor
public class StoredRouteBackendClient {

  private static final String SAVED = "/api/v1/trade-routes/saved";
  private static final String SAVED_ROUTE = SAVED + "/{routeId}";
  private static final String SHARED = "/api/v1/trade-routes/shared";

  private static final ParameterizedTypeReference<List<SavedRouteSummary>> SAVED_LIST =
      new ParameterizedTypeReference<>() {};
  private static final ParameterizedTypeReference<List<SharedRouteSummary>> SHARED_LIST =
      new ParameterizedTypeReference<>() {};

  /** Sends every call through the one filter chain and error mapping. */
  private final BackendApiClient backendApiClient;

  /**
   * Lists the member's saved routes.
   *
   * @return the routes, last opened first
   */
  @NotNull
  public List<SavedRouteSummary> saved() {
    List<SavedRouteSummary> routes = backendApiClient.get(SAVED, SAVED_LIST);
    return routes == null ? List.of() : routes;
  }

  /**
   * Reads a saved route as it is stored; no job starts.
   *
   * @param routeId the route
   * @return the route with its snapshot
   */
  public SavedRouteDetail read(@NotNull UUID routeId) {
    return backendApiClient.get(SAVED_ROUTE, SavedRouteDetail.class, routeId);
  }

  /**
   * Saves a computed route.
   *
   * @param request the name, the note and the job result
   * @return the saved route
   */
  public SavedRouteSummary save(@NotNull SavedRouteCreateRequest request) {
    return backendApiClient.post(SAVED, request, SavedRouteSummary.class);
  }

  /**
   * Changes the name and the note of a saved route.
   *
   * @param routeId the route
   * @param request the name, the note and the version the page last saw
   * @return the changed route
   */
  public SavedRouteSummary relabel(@NotNull UUID routeId, @NotNull SavedRouteLabelRequest request) {
    return backendApiClient.put(SAVED_ROUTE + "/label", request, SavedRouteSummary.class, routeId);
  }

  /**
   * Replaces the content of a saved route by a job result.
   *
   * @param routeId the route
   * @param request the job result and the version the page last saw
   * @return the changed route
   */
  public SavedRouteSummary replaceContent(
      @NotNull UUID routeId, @NotNull SavedRouteContentRequest request) {
    return backendApiClient.put(
        SAVED_ROUTE + "/content", request, SavedRouteSummary.class, routeId);
  }

  /**
   * Opens a saved route: a job plans its cargo anew.
   *
   * @param routeId the route
   * @return the route and the job
   */
  public SavedRouteOpened open(@NotNull UUID routeId) {
    return backendApiClient.post(SAVED_ROUTE + "/open", null, SavedRouteOpened.class, routeId);
  }

  /**
   * Deletes a saved route.
   *
   * @param routeId the route
   * @param contentVersion the version the page last saw
   */
  public void delete(@NotNull UUID routeId, long contentVersion) {
    backendApiClient.delete(
        SAVED_ROUTE + "?contentVersion={contentVersion}", Void.class, routeId, contentVersion);
  }

  /**
   * Lists the routes the member shares.
   *
   * @return the shares, newest first
   */
  @NotNull
  public List<SharedRouteSummary> shared() {
    List<SharedRouteSummary> routes = backendApiClient.get(SHARED, SHARED_LIST);
    return routes == null ? List.of() : routes;
  }

  /**
   * Shares a computed or a saved route.
   *
   * @param request the name and the source
   * @return the share with its code
   */
  public SharedRouteSummary share(@NotNull SharedRouteCreateRequest request) {
    return backendApiClient.post(SHARED, request, SharedRouteSummary.class);
  }

  /**
   * Opens a shared route by its code, which travels in the body only (REQ-TRADE-088).
   *
   * @param request the code
   * @return the route's name and the job that plans its cargo anew
   */
  public SharedRouteOpened openShared(@NotNull SharedRouteOpenRequest request) {
    return backendApiClient.post(SHARED + "/open", request, SharedRouteOpened.class);
  }

  /**
   * Revokes a share.
   *
   * @param routeId the shared route
   */
  public void revoke(@NotNull UUID routeId) {
    backendApiClient.delete(SHARED + "/{routeId}", Void.class, routeId);
  }
}
