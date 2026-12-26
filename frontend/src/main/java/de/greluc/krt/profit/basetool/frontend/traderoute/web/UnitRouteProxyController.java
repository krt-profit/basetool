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

import de.greluc.krt.profit.basetool.frontend.traderoute.client.UnitRouteBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteContentRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteLabelRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.UnitRouteCreateRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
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

/** Relays the reads and writes of the units' routes. The backend checks. */
@Slf4j
@RestController
@RequestMapping("/api/proxy/trade-routes/unit")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER', 'ADMIN')")
public class UnitRouteProxyController {

  private final UnitRouteBackendClient routes;

  /**
   * Lists the unit routes of the active context, or those of one unit.
   *
   * @param orgUnitId the unit, {@code null} for the active context
   * @return the routes, or the backend's failure
   */
  @GetMapping
  @NotNull
  public ResponseEntity<Object> list(@RequestParam(required = false) @Nullable UUID orgUnitId) {
    return relay(
        log,
        "Listing the unit routes",
        () ->
            ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(orgUnitId == null ? routes.list() : routes.list(orgUnitId)));
  }

  /**
   * Lists the units the member may add a route to.
   *
   * @return the units with their counts, or the backend's failure
   */
  @GetMapping("/targets")
  @NotNull
  public ResponseEntity<Object> targets() {
    return relay(
        log,
        "Listing the units a route can go to",
        () -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(routes.targets()));
  }

  /**
   * Reads a unit route as it is stored; no job starts.
   *
   * @param routeId the route
   * @return the route with its snapshot, or the backend's failure
   */
  @GetMapping("/{routeId}")
  @NotNull
  public ResponseEntity<Object> read(@PathVariable @NotNull UUID routeId) {
    return relay(
        log,
        "Reading a unit route",
        () -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(routes.read(routeId)));
  }

  /**
   * Adds a copy of a route to a unit's list.
   *
   * @param request the unit, the route and its label
   * @return the unit route, or the backend's refusal
   */
  @PostMapping
  @NotNull
  public ResponseEntity<Object> add(@RequestBody @NotNull UnitRouteCreateRequest request) {
    return relay(
        log,
        "Adding a unit route",
        () -> ResponseEntity.status(HttpStatus.CREATED).body(routes.add(request)));
  }

  /**
   * Changes the name and the note of a unit route.
   *
   * @param routeId the route
   * @param request the name, the note and the version the page last saw
   * @return the changed route, or the backend's refusal
   */
  @PutMapping("/{routeId}/label")
  @NotNull
  public ResponseEntity<Object> relabel(
      @PathVariable @NotNull UUID routeId, @RequestBody @NotNull SavedRouteLabelRequest request) {
    return relay(
        log, "Renaming a unit route", () -> ResponseEntity.ok(routes.relabel(routeId, request)));
  }

  /**
   * Replaces the content of a unit route by a job result.
   *
   * @param routeId the route
   * @param request the job result and the version the page last saw
   * @return the changed route, or the backend's refusal
   */
  @PutMapping("/{routeId}/content")
  @NotNull
  public ResponseEntity<Object> replaceContent(
      @PathVariable @NotNull UUID routeId, @RequestBody @NotNull SavedRouteContentRequest request) {
    return relay(
        log,
        "Updating a unit route",
        () -> ResponseEntity.ok(routes.replaceContent(routeId, request)));
  }

  /**
   * Opens a unit route: a job plans its cargo anew.
   *
   * @param routeId the route
   * @return the route and the job, or the backend's refusal
   */
  @PostMapping("/{routeId}/open")
  @NotNull
  public ResponseEntity<Object> open(@PathVariable @NotNull UUID routeId) {
    return relay(
        log,
        "Opening a unit route",
        () -> ResponseEntity.status(HttpStatus.ACCEPTED).body(routes.open(routeId)));
  }

  /**
   * Deletes a unit route.
   *
   * @param routeId the route
   * @param contentVersion the version the page last saw
   * @return no content, or the backend's refusal
   */
  @DeleteMapping("/{routeId}")
  @NotNull
  public ResponseEntity<Object> delete(
      @PathVariable @NotNull UUID routeId, @RequestParam long contentVersion) {
    return relay(
        log,
        "Deleting a unit route",
        () -> {
          routes.delete(routeId, contentVersion);
          return ResponseEntity.noContent().build();
        });
  }
}
