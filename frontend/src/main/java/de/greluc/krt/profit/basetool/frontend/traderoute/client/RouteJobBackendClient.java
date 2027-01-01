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
import de.greluc.krt.profit.basetool.frontend.starmap.model.MeasuringDrivesDto;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RouteAlternativesRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RouteCandidatesRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RouteChoicesResponse;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RouteJob;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RouteOptimiseRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RouteReplanRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RouteRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.ShipChoicesResponse;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.ShipChoicesResponse.OwnShipChoice;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.StopOverheadsResponse;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.StopOverheadsUpdateRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;

/** Typed backend client of the route requests and their jobs, over {@link BackendApiClient}. */
@Service
@RequiredArgsConstructor
public class RouteJobBackendClient {

  private static final String CHOICES = "/api/v1/trade-routes/choices";
  private static final String SHIPS = CHOICES + "/ships";
  private static final String DRIVES =
      "/api/v1/starmap/measurements/drives?shipTypeId={shipTypeId}";
  private static final String JOBS = "/api/v1/trade-routes/jobs";
  private static final String JOB = JOBS + "/{jobId}";
  private static final String OVERHEADS = "/api/v1/trade-routes/stop-overheads";

  /** Sends every call through the one filter chain and error mapping. */
  private final BackendApiClient backendApiClient;

  /**
   * Reads what a route request can name.
   *
   * @return the choices with the limits of a request
   */
  public RouteChoicesResponse choices() {
    return backendApiClient.get(CHOICES, RouteChoicesResponse.class);
  }

  /**
   * Reads the ships the member can plan with.
   *
   * @param summary whether to defer stored loadouts
   * @return their own ships and the offered types
   */
  public ShipChoicesResponse ships(boolean summary) {
    return backendApiClient.get(
        summary ? SHIPS + "?summary=true" : SHIPS, ShipChoicesResponse.class);
  }

  /**
   * Reads all outfits of one hangar ship.
   *
   * @param shipId the member's selected ship
   * @return the complete ship choice
   */
  public OwnShipChoice ship(@NotNull UUID shipId) {
    return backendApiClient.get(SHIPS + "/{shipId}", OwnShipChoice.class, shipId);
  }

  /**
   * Reads the quantum drives a ship type can fly with.
   *
   * @param shipTypeId the ship type
   * @return the drives
   */
  public MeasuringDrivesDto drives(@NotNull UUID shipTypeId) {
    return backendApiClient.get(DRIVES, MeasuringDrivesDto.class, shipTypeId);
  }

  /**
   * Starts a search.
   *
   * @param request what to search
   * @return the job
   */
  public RouteJob search(@NotNull RouteRequest request) {
    return backendApiClient.post(JOBS + "/search", request, RouteJob.class);
  }

  /**
   * Plans the cargo of a given stop order.
   *
   * @param request the route and what happens to its cargo
   * @param device the kind of device a flight is edited from, or {@code null}
   * @return the job
   */
  public RouteJob replan(@NotNull RouteReplanRequest request, @Nullable FlightDevice device) {
    return edit("/replan", request, device);
  }

  /**
   * Searches better stops around the pinned ones.
   *
   * @param request the route
   * @param device the kind of device a flight is edited from, or {@code null}
   * @return the job
   */
  public RouteJob optimise(@NotNull RouteOptimiseRequest request, @Nullable FlightDevice device) {
    return edit("/optimise", request, device);
  }

  /**
   * Ranks terminals for one more stop.
   *
   * @param request the route and the position
   * @return the job
   */
  public RouteJob candidates(@NotNull RouteCandidatesRequest request) {
    return backendApiClient.post(JOBS + "/candidates", request, RouteJob.class);
  }

  /**
   * Searches further commodities at a stop.
   *
   * @param request the route and the stop
   * @return the job
   */
  public RouteJob alternatives(@NotNull RouteAlternativesRequest request) {
    return backendApiClient.post(JOBS + "/alternatives", request, RouteJob.class);
  }

  /**
   * Reads a job.
   *
   * @param jobId the job
   * @return the job as it stands
   */
  public RouteJob read(@NotNull UUID jobId) {
    return backendApiClient.get(JOB, RouteJob.class, jobId);
  }

  /**
   * Stops a job; it keeps the best it found.
   *
   * @param jobId the job
   * @return the job as it stands
   */
  public RouteJob stop(@NotNull UUID jobId) {
    return backendApiClient.post(JOB + "/stop", null, RouteJob.class, jobId);
  }

  /**
   * Reads the member's stop times.
   *
   * @return the stored minutes, the defaults and the version
   */
  public StopOverheadsResponse stopOverheads() {
    return backendApiClient.get(OVERHEADS, StopOverheadsResponse.class);
  }

  /**
   * Replaces the member's stop times.
   *
   * @param request the minutes and the version the page last saw
   * @return the stored minutes and their new version
   */
  public StopOverheadsResponse replaceStopOverheads(@NotNull StopOverheadsUpdateRequest request) {
    return backendApiClient.put(OVERHEADS, request, StopOverheadsResponse.class);
  }

  private RouteJob edit(
      @NotNull String kind, @NotNull Object request, @Nullable FlightDevice device) {
    String uri = JOBS + kind;
    return backendApiClient.execute(
        HttpMethod.POST,
        uri,
        client -> client.post().uri(uri).headers(FlightDevice.header(device)).bodyValue(request),
        response -> response.bodyToMono(RouteJob.class));
  }
}
