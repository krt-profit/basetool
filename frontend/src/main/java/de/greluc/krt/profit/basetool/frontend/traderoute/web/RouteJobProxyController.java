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

import de.greluc.krt.profit.basetool.frontend.traderoute.client.FlightDevice;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.RouteJobBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RouteAlternativesRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RouteCandidatesRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RouteOptimiseRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RouteReplanRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RouteRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.StopOverheadsUpdateRequest;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Relays the route requests of the planner and their jobs (REQ-TRADE-039). The backend checks. */
@Slf4j
@RestController
@RequestMapping("/api/proxy/trade-routes")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER', 'ADMIN')")
public class RouteJobProxyController {

  private final RouteJobBackendClient jobs;

  /**
   * Reads what a route request can name.
   *
   * @return the choices, or the backend's failure
   */
  @GetMapping("/choices")
  @NotNull
  public ResponseEntity<Object> choices() {
    return read("Reading the choices of a route", jobs::choices);
  }

  /**
   * Reads the ships the member can plan with.
   *
   * @param summary whether to defer stored loadouts
   * @return the ships, or the backend's failure
   */
  @GetMapping("/choices/ships")
  @NotNull
  public ResponseEntity<Object> ships(@RequestParam(defaultValue = "false") boolean summary) {
    return read("Reading the ships of a route", () -> jobs.ships(summary));
  }

  /**
   * Reads the selected ship with all its loadouts.
   *
   * @param shipId the member's hangar ship
   * @return the ship, or the backend's failure
   */
  @GetMapping("/choices/ships/{shipId}")
  @NotNull
  public ResponseEntity<Object> ship(@PathVariable @NotNull UUID shipId) {
    return read("Reading the outfits of a route ship", () -> jobs.ship(shipId));
  }

  /**
   * Reads the quantum drives a ship type can fly with.
   *
   * @param shipTypeId the ship type
   * @return the drives, or the backend's failure
   */
  @GetMapping("/choices/ship-types/{shipTypeId}/drives")
  @NotNull
  public ResponseEntity<Object> drives(@PathVariable @NotNull UUID shipTypeId) {
    return read("Reading the drives of a ship type", () -> jobs.drives(shipTypeId));
  }

  /**
   * Starts a search.
   *
   * @param request what to search
   * @return the job, or the backend's refusal with its {@code Retry-After}
   */
  @PostMapping("/jobs/search")
  @NotNull
  public ResponseEntity<Object> search(@RequestBody @NotNull RouteRequest request) {
    return start("Starting a route search", () -> jobs.search(request));
  }

  /**
   * Plans the cargo of a given stop order.
   *
   * @param request the route and what happens to its cargo
   * @param device the kind of device it comes from, or {@code null}
   * @return the job, or the backend's refusal with its {@code Retry-After}
   */
  @PostMapping("/jobs/replan")
  @NotNull
  public ResponseEntity<Object> replan(
      @RequestBody @NotNull RouteReplanRequest request,
      @RequestHeader(name = FlightDevice.HEADER, required = false) @Nullable FlightDevice device) {
    return start("Planning a route's cargo", () -> jobs.replan(request, device));
  }

  /**
   * Searches better stops around the pinned ones.
   *
   * @param request the route
   * @param device the kind of device it comes from, or {@code null}
   * @return the job, or the backend's refusal with its {@code Retry-After}
   */
  @PostMapping("/jobs/optimise")
  @NotNull
  public ResponseEntity<Object> optimise(
      @RequestBody @NotNull RouteOptimiseRequest request,
      @RequestHeader(name = FlightDevice.HEADER, required = false) @Nullable FlightDevice device) {
    return start("Optimising a route", () -> jobs.optimise(request, device));
  }

  /**
   * Ranks terminals for one more stop.
   *
   * @param request the route and the position
   * @return the job, or the backend's refusal with its {@code Retry-After}
   */
  @PostMapping("/jobs/candidates")
  @NotNull
  public ResponseEntity<Object> candidates(@RequestBody @NotNull RouteCandidatesRequest request) {
    return start("Ranking a further stop", () -> jobs.candidates(request));
  }

  /**
   * Searches further commodities at a stop.
   *
   * @param request the route and the stop
   * @return the job, or the backend's refusal with its {@code Retry-After}
   */
  @PostMapping("/jobs/alternatives")
  @NotNull
  public ResponseEntity<Object> alternatives(
      @RequestBody @NotNull RouteAlternativesRequest request) {
    return start("Searching further commodities", () -> jobs.alternatives(request));
  }

  /**
   * Reads a job.
   *
   * @param jobId the job
   * @return the job as it stands, or the backend's failure
   */
  @GetMapping("/jobs/{jobId}")
  @NotNull
  public ResponseEntity<Object> job(@PathVariable @NotNull UUID jobId) {
    return read("Reading a route job", () -> jobs.read(jobId));
  }

  /**
   * Stops a job; it keeps the best it found.
   *
   * @param jobId the job
   * @return the job as it stands, or the backend's failure
   */
  @PostMapping("/jobs/{jobId}/stop")
  @NotNull
  public ResponseEntity<Object> stop(@PathVariable @NotNull UUID jobId) {
    return read("Stopping a route job", () -> jobs.stop(jobId));
  }

  /**
   * Reads the member's stop times.
   *
   * @return the minutes, or the backend's failure
   */
  @GetMapping("/stop-overheads")
  @NotNull
  public ResponseEntity<Object> stopOverheads() {
    return read("Reading the stop times", jobs::stopOverheads);
  }

  /**
   * Replaces the member's stop times.
   *
   * @param request the minutes and the version the page last saw
   * @return the stored minutes, or the backend's refusal
   */
  @PutMapping("/stop-overheads")
  @NotNull
  public ResponseEntity<Object> replaceStopOverheads(
      @RequestBody @NotNull StopOverheadsUpdateRequest request) {
    return read("Storing the stop times", () -> jobs.replaceStopOverheads(request));
  }

  @NotNull
  private static ResponseEntity<Object> start(
      @NotNull String operation, @NotNull Supplier<Object> call) {
    return relay(log, operation, () -> ResponseEntity.status(HttpStatus.ACCEPTED).body(call.get()));
  }

  @NotNull
  private static ResponseEntity<Object> read(
      @NotNull String operation, @NotNull Supplier<Object> call) {
    return relay(
        log,
        operation,
        () -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(call.get()));
  }
}
