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

package de.greluc.krt.profit.basetool.frontend.traderoute.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.traderoute.client.MissionRouteBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRouteContentRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRouteCreateRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRouteOrderRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRoutePlanRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRouteSearchRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteLabelRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Relays the reads and writes of a mission's trade routes. The backend checks. */
@Slf4j
@RestController
@RequestMapping("/api/proxy/missions/{missionId}/trade-routes")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER', 'ADMIN')")
public class MissionRouteProxyController {

  private final MissionRouteBackendClient routes;

  /**
   * Lists the routes of a mission.
   *
   * @param missionId the mission
   * @return the routes, or the backend's failure
   */
  @GetMapping
  @NotNull
  public ResponseEntity<Object> list(@PathVariable @NotNull UUID missionId) {
    return relay(
        log,
        "Listing a mission's routes",
        () ->
            ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(routes.list(missionId)));
  }

  /**
   * Reads a route with its stored plan.
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the route, or the backend's failure
   */
  @GetMapping("/{routeId}")
  @NotNull
  public ResponseEntity<Object> read(
      @PathVariable @NotNull UUID missionId, @PathVariable @NotNull UUID routeId) {
    return relay(
        log,
        "Reading a mission route",
        () ->
            ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(routes.read(missionId, routeId)));
  }

  /**
   * Pulls a copy of a route into the mission.
   *
   * @param missionId the mission
   * @param request the source, the label and the version of the order
   * @return the mission's routes, or the backend's refusal
   */
  @PostMapping
  @NotNull
  public ResponseEntity<Object> add(
      @PathVariable @NotNull UUID missionId,
      @RequestBody @NotNull MissionRouteCreateRequest request) {
    return relay(
        log,
        "Adding a mission route",
        () -> ResponseEntity.status(HttpStatus.CREATED).body(routes.add(missionId, request)));
  }

  /**
   * Sets the order of the mission's routes.
   *
   * @param missionId the mission
   * @param request the new order and the version it is based on
   * @return the mission's routes, or the backend's refusal
   */
  @PutMapping("/order")
  @NotNull
  public ResponseEntity<Object> reorder(
      @PathVariable @NotNull UUID missionId,
      @RequestBody @NotNull MissionRouteOrderRequest request) {
    return relay(
        log,
        "Reordering a mission's routes",
        () -> ResponseEntity.ok(routes.reorder(missionId, request)));
  }

  /**
   * Changes the name and the note of a route.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param request the name, the note and the version the page last saw
   * @return the changed route, or the backend's refusal
   */
  @PutMapping("/{routeId}/label")
  @NotNull
  public ResponseEntity<Object> relabel(
      @PathVariable @NotNull UUID missionId,
      @PathVariable @NotNull UUID routeId,
      @RequestBody @NotNull SavedRouteLabelRequest request) {
    return relay(
        log,
        "Renaming a mission route",
        () -> ResponseEntity.ok(routes.relabel(missionId, routeId, request)));
  }

  /**
   * Replaces the stored plan of a route by a job result.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param request the job result, its fleet and the version the page last saw
   * @return the changed route, or the backend's refusal
   */
  @PutMapping("/{routeId}/content")
  @NotNull
  public ResponseEntity<Object> replaceContent(
      @PathVariable @NotNull UUID missionId,
      @PathVariable @NotNull UUID routeId,
      @RequestBody @NotNull MissionRouteContentRequest request) {
    return relay(
        log,
        "Updating a mission route",
        () -> ResponseEntity.ok(routes.replaceContent(missionId, routeId, request)));
  }

  /**
   * Takes a route out of the mission.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param routesVersion the version of the order the page last saw
   * @return the routes that are left, or the backend's refusal
   */
  @DeleteMapping("/{routeId}")
  @NotNull
  public ResponseEntity<Object> remove(
      @PathVariable @NotNull UUID missionId,
      @PathVariable @NotNull UUID routeId,
      @RequestParam long routesVersion) {
    return relay(
        log,
        "Removing a mission route",
        () -> ResponseEntity.ok(routes.remove(missionId, routeId, routesVersion)));
  }

  /**
   * Opens a route: a job plans its cargo anew for today's fleet.
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the job, or the backend's refusal
   */
  @PostMapping("/{routeId}/open")
  @NotNull
  public ResponseEntity<Object> open(
      @PathVariable @NotNull UUID missionId, @PathVariable @NotNull UUID routeId) {
    return relay(
        log,
        "Opening a mission route",
        () -> ResponseEntity.status(HttpStatus.ACCEPTED).body(routes.open(missionId, routeId)));
  }

  /**
   * Plans a copy of a route the member can save, share or edit.
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the job, or the backend's refusal
   */
  @PostMapping("/{routeId}/copy")
  @NotNull
  public ResponseEntity<Object> copy(
      @PathVariable @NotNull UUID missionId, @PathVariable @NotNull UUID routeId) {
    return relay(
        log,
        "Copying a mission route",
        () -> ResponseEntity.status(HttpStatus.ACCEPTED).body(routes.copy(missionId, routeId)));
  }

  /**
   * Plans a route's cargo for another fleet or with other stop times.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param request the fleet and the stop times
   * @return the job, or the backend's refusal
   */
  @PostMapping("/{routeId}/plan")
  @NotNull
  public ResponseEntity<Object> plan(
      @PathVariable @NotNull UUID missionId,
      @PathVariable @NotNull UUID routeId,
      @RequestBody @NotNull MissionRoutePlanRequest request) {
    return relay(
        log,
        "Planning a mission route",
        () ->
            ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(routes.plan(missionId, routeId, request)));
  }

  /**
   * Searches the best routes for a fleet of the mission.
   *
   * @param missionId the mission
   * @param request the fleet and the route whose request counts
   * @return the job, or the backend's refusal
   */
  @PostMapping("/search")
  @NotNull
  public ResponseEntity<Object> search(
      @PathVariable @NotNull UUID missionId,
      @RequestBody @NotNull MissionRouteSearchRequest request) {
    return relay(
        log,
        "Searching routes for a mission's fleet",
        () -> ResponseEntity.status(HttpStatus.ACCEPTED).body(routes.search(missionId, request)));
  }
}
