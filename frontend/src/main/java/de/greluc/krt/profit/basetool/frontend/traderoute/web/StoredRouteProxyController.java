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

import de.greluc.krt.profit.basetool.frontend.traderoute.client.StoredRouteBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteContentRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteLabelRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SharedRouteCreateRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SharedRouteOpenRequest;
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

/** Relays the reads and writes of saved and shared routes. The backend checks. */
@Slf4j
@RestController
@RequestMapping("/api/proxy/trade-routes")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER', 'ADMIN')")
public class StoredRouteProxyController {

  private final StoredRouteBackendClient routes;

  /**
   * Lists the member's saved routes.
   *
   * @return the routes, or the backend's failure
   */
  @GetMapping("/saved")
  @NotNull
  public ResponseEntity<Object> saved() {
    return relay(
        log,
        "Listing the saved routes",
        () -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(routes.saved()));
  }

  /**
   * Reads a saved route as it is stored; no job starts.
   *
   * @param routeId the route
   * @return the route with its snapshot, or the backend's failure
   */
  @GetMapping("/saved/{routeId}")
  @NotNull
  public ResponseEntity<Object> read(@PathVariable @NotNull UUID routeId) {
    return relay(
        log,
        "Reading a saved route",
        () -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(routes.read(routeId)));
  }

  /**
   * Saves a computed route.
   *
   * @param request the name, the note and the job result
   * @return the saved route, or the backend's refusal
   */
  @PostMapping("/saved")
  @NotNull
  public ResponseEntity<Object> save(@RequestBody @NotNull SavedRouteCreateRequest request) {
    return relay(
        log,
        "Saving a route",
        () -> ResponseEntity.status(HttpStatus.CREATED).body(routes.save(request)));
  }

  /**
   * Changes the name and the note of a saved route.
   *
   * @param routeId the route
   * @param request the name, the note and the version the page last saw
   * @return the changed route, or the backend's refusal
   */
  @PutMapping("/saved/{routeId}/label")
  @NotNull
  public ResponseEntity<Object> relabel(
      @PathVariable @NotNull UUID routeId, @RequestBody @NotNull SavedRouteLabelRequest request) {
    return relay(
        log, "Renaming a saved route", () -> ResponseEntity.ok(routes.relabel(routeId, request)));
  }

  /**
   * Replaces the content of a saved route by a job result.
   *
   * @param routeId the route
   * @param request the job result and the version the page last saw
   * @return the changed route, or the backend's refusal
   */
  @PutMapping("/saved/{routeId}/content")
  @NotNull
  public ResponseEntity<Object> replaceContent(
      @PathVariable @NotNull UUID routeId, @RequestBody @NotNull SavedRouteContentRequest request) {
    return relay(
        log,
        "Updating a saved route",
        () -> ResponseEntity.ok(routes.replaceContent(routeId, request)));
  }

  /**
   * Opens a saved route: a job plans its cargo anew.
   *
   * @param routeId the route
   * @return the route and the job, or the backend's refusal
   */
  @PostMapping("/saved/{routeId}/open")
  @NotNull
  public ResponseEntity<Object> open(@PathVariable @NotNull UUID routeId) {
    return relay(
        log,
        "Opening a saved route",
        () -> ResponseEntity.status(HttpStatus.ACCEPTED).body(routes.open(routeId)));
  }

  /**
   * Deletes a saved route.
   *
   * @param routeId the route
   * @param contentVersion the version the page last saw
   * @return no content, or the backend's refusal
   */
  @DeleteMapping("/saved/{routeId}")
  @NotNull
  public ResponseEntity<Object> delete(
      @PathVariable @NotNull UUID routeId, @RequestParam long contentVersion) {
    return relay(
        log,
        "Deleting a saved route",
        () -> {
          routes.delete(routeId, contentVersion);
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * Lists the member's shares.
   *
   * @return the shares with their codes, or the backend's failure
   */
  @GetMapping("/shared")
  @NotNull
  public ResponseEntity<Object> shared() {
    return relay(
        log,
        "Listing the shared routes",
        () -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(routes.shared()));
  }

  /**
   * Shares a computed or a saved route.
   *
   * @param request the name and the source
   * @return the share with its code, or the backend's refusal
   */
  @PostMapping("/shared")
  @NotNull
  public ResponseEntity<Object> share(@RequestBody @NotNull SharedRouteCreateRequest request) {
    return relay(
        log,
        "Sharing a route",
        () -> ResponseEntity.status(HttpStatus.CREATED).body(routes.share(request)));
  }

  /**
   * Opens a shared route by its code, which travels in the body only (REQ-TRADE-088).
   *
   * @param request the code
   * @return the route's name and the job, or the backend's refusal
   */
  @PostMapping("/shared/open")
  @NotNull
  public ResponseEntity<Object> openShared(@RequestBody @NotNull SharedRouteOpenRequest request) {
    return relay(
        log,
        "Opening a shared route",
        () -> ResponseEntity.status(HttpStatus.ACCEPTED).body(routes.openShared(request)));
  }

  /**
   * Revokes a share.
   *
   * @param routeId the shared route
   * @return no content, or the backend's refusal
   */
  @DeleteMapping("/shared/{routeId}")
  @NotNull
  public ResponseEntity<Object> revoke(@PathVariable @NotNull UUID routeId) {
    return relay(
        log,
        "Revoking a shared route",
        () -> {
          routes.revoke(routeId);
          return ResponseEntity.noContent().build();
        });
  }
}
