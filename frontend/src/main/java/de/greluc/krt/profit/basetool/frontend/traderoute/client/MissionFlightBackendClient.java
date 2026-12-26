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
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightHistoryDetail;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightHistoryLine;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MemberFlight;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionFlightStartRequest;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/**
 * Typed backend client of the flights of a mission's routes, over {@link BackendApiClient}. Every
 * other write to a flight goes through {@link FlightBackendClient}.
 */
@Service
@RequiredArgsConstructor
public class MissionFlightBackendClient {

  private static final String ROUTE = "/api/v1/missions/{missionId}/trade-routes/{routeId}";
  private static final String RUNNING = ROUTE + "/flight";
  private static final String ENDED = ROUTE + "/flights";

  private static final ParameterizedTypeReference<List<FlightHistoryLine>> LINES =
      new ParameterizedTypeReference<>() {};

  /** Sends every call through the one filter chain and error mapping. */
  private final BackendApiClient backendApiClient;

  /**
   * Starts the flight of a mission route, or shows the one that runs.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param request the id of this start
   * @return the flight
   */
  public MemberFlight start(
      @NotNull UUID missionId, @NotNull UUID routeId, @NotNull MissionFlightStartRequest request) {
    return backendApiClient.post(RUNNING, request, MemberFlight.class, missionId, routeId);
  }

  /**
   * Reads the running flight of a mission route.
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the flight, empty when nobody flies the route
   */
  @NotNull
  public Optional<MemberFlight> running(@NotNull UUID missionId, @NotNull UUID routeId) {
    return RunningFlight.of(
        () -> backendApiClient.get(RUNNING, MemberFlight.class, missionId, routeId));
  }

  /**
   * Lists the ended flights of a mission route.
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the entries, the last ended first
   */
  @NotNull
  public List<FlightHistoryLine> ended(@NotNull UUID missionId, @NotNull UUID routeId) {
    List<FlightHistoryLine> lines = backendApiClient.get(ENDED, LINES, missionId, routeId);
    return lines == null ? List.of() : lines;
  }

  /**
   * Reads an ended flight of a mission route with what each ship traded.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param entryId the entry
   * @return the ended flight
   */
  public FlightHistoryDetail ended(
      @NotNull UUID missionId, @NotNull UUID routeId, @NotNull UUID entryId) {
    return backendApiClient.get(
        ENDED + "/{entryId}", FlightHistoryDetail.class, missionId, routeId, entryId);
  }
}
