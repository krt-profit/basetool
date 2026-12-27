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

import de.greluc.krt.profit.basetool.frontend.traderoute.client.MissionFlightBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionFlightStartRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Relays the start and the reads of the flights of a mission's routes (REQ-TRADE-136,
 * REQ-TRADE-162). The backend checks.
 */
@Slf4j
@RestController
@RequestMapping("/api/proxy/missions/{missionId}/trade-routes/{routeId}")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER', 'ADMIN')")
public class MissionFlightProxyController {

  private final MissionFlightBackendClient flights;

  /**
   * Starts the flight of a mission route, or shows the one that runs.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param request the id of this start
   * @return the flight, or the backend's refusal
   */
  @PostMapping("/flight")
  @NotNull
  public ResponseEntity<Object> start(
      @PathVariable @NotNull UUID missionId,
      @PathVariable @NotNull UUID routeId,
      @RequestBody @NotNull MissionFlightStartRequest request) {
    return relay(
        log,
        "Starting a mission flight",
        () -> FlightAnswers.fresh(flights.start(missionId, routeId, request)));
  }

  /**
   * Reads the running flight of a mission route.
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the flight, {@code 204} when nobody flies the route, or the backend's failure
   */
  @GetMapping("/flight")
  @NotNull
  public ResponseEntity<Object> running(
      @PathVariable @NotNull UUID missionId, @PathVariable @NotNull UUID routeId) {
    return relay(
        log,
        "Reading a mission flight",
        () -> FlightAnswers.running(flights.running(missionId, routeId)));
  }

  /**
   * Lists the ended flights of a mission route.
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the entries, or the backend's failure
   */
  @GetMapping("/flights")
  @NotNull
  public ResponseEntity<Object> ended(
      @PathVariable @NotNull UUID missionId, @PathVariable @NotNull UUID routeId) {
    return relay(
        log,
        "Listing the ended mission flights",
        () -> FlightAnswers.fresh(flights.ended(missionId, routeId)));
  }

  /**
   * Reads an ended flight of a mission route with what each ship traded.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param entryId the entry
   * @return the ended flight, or the backend's failure
   */
  @GetMapping("/flights/{entryId}")
  @NotNull
  public ResponseEntity<Object> ended(
      @PathVariable @NotNull UUID missionId,
      @PathVariable @NotNull UUID routeId,
      @PathVariable @NotNull UUID entryId) {
    return relay(
        log,
        "Reading an ended mission flight",
        () -> FlightAnswers.fresh(flights.ended(missionId, routeId, entryId)));
  }
}
