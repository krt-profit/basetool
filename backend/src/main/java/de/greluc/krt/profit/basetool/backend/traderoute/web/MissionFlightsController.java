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

package de.greluc.krt.profit.basetool.backend.traderoute.web;

import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryLine;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MissionFlightStartRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionFlights;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Starts and shows the flights of a mission's routes (REQ-TRADE-136, REQ-TRADE-152). Every other
 * write names the flight and goes to {@link FlightsController}, which asks the mission who may.
 */
@RestController
@RequestMapping("/api/v1/missions/{missionId}/trade-routes/{routeId}")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER','ADMIN')")
@Tag(name = "Trade routes", description = "Trade routes over the commodity terminals.")
@SecurityRequirement(name = "bearer-jwt")
public class MissionFlightsController {

  private final MissionFlights flights;

  /**
   * Starts the flight of a mission route, or shows the one that runs.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param request the id of this start
   * @param memberId the caller
   * @return the flight
   */
  @PostMapping("/flight")
  @Operation(
      summary = "Fly a mission route with its whole fleet.",
      description =
          "The server takes the stored plan. While the route is flown already, it shows that "
              + "flight and starts none.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The running flight."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(
        responseCode = "403",
        description =
            "The caller may not see the mission, or neither belongs to the fleet's crews nor "
                + "manages the mission."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such route."),
    @ApiResponse(
        responseCode = "409",
        description = "TRADE_ROUTE_MISSION_FINISHED or TRADE_ROUTE_FLIGHT_START_USED.")
  })
  public MemberFlight startMissionFlight(
      @PathVariable UUID missionId,
      @PathVariable UUID routeId,
      @Valid @RequestBody MissionFlightStartRequest request,
      @CurrentUserId UUID memberId) {
    return flights.start(
        new JobOwner(memberId, RouteJobChannel.WEB), missionId, routeId, request.startId());
  }

  /**
   * Shows the flight of a mission route.
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the flight or 204 when nobody flies the route
   */
  @GetMapping("/flight")
  @Operation(
      summary = "Show the running flight of a mission route.",
      description = "Every reader of the mission sees it; it says what the caller may do.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The running flight."),
    @ApiResponse(responseCode = "204", description = "Nobody flies the route.", content = @Content),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not see the mission."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such route.")
  })
  public ResponseEntity<MemberFlight> showMissionFlight(
      @PathVariable UUID missionId, @PathVariable UUID routeId) {
    return CurrentFlight.read(() -> flights.show(missionId, routeId));
  }

  /**
   * Lists the ended flights of a mission route.
   *
   * @param missionId the mission
   * @param routeId the route
   * @return the entries, the latest first
   */
  @GetMapping("/flights")
  @Operation(summary = "List the ended flights of a mission route.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The entries, the latest first."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not see the mission."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such route.")
  })
  public List<FlightHistoryLine> listEndedMissionFlights(
      @PathVariable UUID missionId, @PathVariable UUID routeId) {
    return flights.ended(missionId, routeId);
  }

  /**
   * Shows an ended flight of a mission route.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param entryId the entry
   * @return the entry with its route and trades
   */
  @GetMapping("/flights/{entryId}")
  @Operation(
      summary = "Show an ended flight of a mission route with what each ship traded.",
      description = "It names no drive that came from a loadout.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The entry."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not see the mission."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off, or there is no such route or entry.")
  })
  public FlightHistoryDetail showEndedMissionFlight(
      @PathVariable UUID missionId, @PathVariable UUID routeId, @PathVariable UUID entryId) {
    return flights.ended(missionId, routeId, entryId);
  }
}
