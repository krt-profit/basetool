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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightHistory;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteLabel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteSummary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The caller's ended flights (REQ-TRADE-150); another member's entry answers 404. */
@RestController
@RequestMapping("/api/v1/trade-routes/flight-history")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER','ADMIN')")
@Tag(name = "Trade routes", description = "Trade routes over the commodity terminals.")
@SecurityRequirement(name = "bearer-jwt")
public class FlightHistoryController {

  private final FlightHistory history;

  /**
   * Lists the caller's ended flights.
   *
   * @param memberId the caller
   * @return the entries, the last ended first
   */
  @GetMapping
  @Operation(summary = "List the caller's ended flights, the last ended first.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The entries, at most 100."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The route tool is switched off.")
  })
  public List<FlightHistoryLine> listEndedFlights(@CurrentUserId UUID memberId) {
    return history.list(memberId);
  }

  /**
   * Shows one of the caller's ended flights.
   *
   * @param entryId the entry
   * @param memberId the caller
   * @return the flight with what was traded
   */
  @GetMapping("/{entryId}")
  @Operation(summary = "Show an ended flight with what was traded.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The ended flight."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such entry.")
  })
  public FlightHistoryDetail showEndedFlight(
      @PathVariable UUID entryId, @CurrentUserId UUID memberId) {
    return history.show(memberId, entryId);
  }

  /**
   * Deletes one of the caller's ended flights for good.
   *
   * @param entryId the entry
   * @param memberId the caller
   */
  @DeleteMapping("/{entryId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Delete an ended flight for good.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The entry is gone."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such entry.")
  })
  public void deleteEndedFlight(@PathVariable UUID entryId, @CurrentUserId UUID memberId) {
    history.delete(memberId, entryId);
  }

  /**
   * Plans the cargo of an ended flight's stops on today's data.
   *
   * @param entryId the entry
   * @param memberId the caller
   * @return the job
   */
  @PostMapping("/{entryId}/replan")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @Operation(
      summary = "Plan the cargo of an ended flight's stops on today's data.",
      description = "No flight starts by itself.")
  @ApiResponses({
    @ApiResponse(responseCode = "202", description = "The job."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such entry."),
    @ApiResponse(
        responseCode = "429",
        description = "TRADE_ROUTE_BUDGET_EXCEEDED or TRADE_ROUTE_EDIT_LIMIT_REACHED."),
    @ApiResponse(
        responseCode = "503",
        description = "TRADE_ROUTE_FAST_LANE_BUSY, or the jobs cannot be stored right now.")
  })
  public RouteJob replanEndedFlight(@PathVariable UUID entryId, @CurrentUserId UUID memberId) {
    return history.planAgain(new JobOwner(memberId, RouteJobChannel.WEB), entryId);
  }

  /**
   * Saves the final route of one of the caller's ended flights.
   *
   * @param entryId the entry
   * @param label what the caller calls the route
   * @param memberId the caller
   * @return the saved route
   */
  @PostMapping("/{entryId}/save")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(
      summary = "Save the final route of an ended flight.",
      description = "Its cargo is planned anew on today's data, not taken from what was traded.")
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "The saved route."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such entry."),
    @ApiResponse(
        responseCode = "409",
        description = "TRADE_ROUTE_SAVED_LIMIT_REACHED or TRADE_ROUTE_FLIGHT_NOT_PLANNABLE."),
    @ApiResponse(responseCode = "429", description = "TRADE_ROUTE_BUDGET_EXCEEDED.")
  })
  public SavedRouteSummary saveEndedFlight(
      @PathVariable UUID entryId,
      @Valid @RequestBody SavedRouteLabel label,
      @CurrentUserId UUID memberId) {
    return history.save(new JobOwner(memberId, RouteJobChannel.WEB), entryId, label);
  }
}
