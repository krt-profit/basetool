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
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightDevice;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightEnded;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightMarksRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStartRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStepRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightTickRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightWriteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightChanges;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnding;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightProgress;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightStarting;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightWriter;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Flies the caller's one route (REQ-TRADE-133). The member always comes from the token; another
 * member's flight answers like none. A call that names the flight of a mission changes that one, as
 * far as the mission lets the caller (REQ-TRADE-137).
 */
@RestController
@RequestMapping("/api/v1/trade-routes/flight")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER','ADMIN')")
@Tag(name = "Trade routes", description = "Trade routes over the commodity terminals.")
@SecurityRequirement(name = "bearer-jwt")
public class FlightsController {

  private final FlightStarting starting;
  private final FlightProgress progress;
  private final FlightChanges changes;
  private final FlightEnding ending;

  /**
   * Shows the caller's flight.
   *
   * @param memberId the caller
   * @return the flight or 204 when the caller has none
   */
  @GetMapping
  @Operation(summary = "Show the route the caller flies.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The flight."),
    @ApiResponse(
        responseCode = "204",
        description = "The caller has no flight.",
        content = @Content),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(
        responseCode = "403",
        description = "The caller is no member or may only watch the flight."),
    @ApiResponse(responseCode = "404", description = "The tool is off.")
  })
  public ResponseEntity<MemberFlight> showFlight(@CurrentUserId UUID memberId) {
    return CurrentFlight.read(() -> changes.show(memberId));
  }

  /**
   * Starts a flight on a route one of the caller's jobs found.
   *
   * @param request the job's route and what it was opened from
   * @param device the kind of device the page names, or {@code null}
   * @param memberId the caller
   * @return the flight
   */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(
      summary = "Fly a computed route.",
      description = "The server takes the route from the job; a body with more is a 400.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "201",
        description = "The flight, also when a request with this start id began it before."),
    @ApiResponse(
        responseCode = "400",
        description = "Validation failed, or the route has a single stop."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(
        responseCode = "403",
        description = "The caller is no member or may only watch the flight."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off, the job has expired or the saved route is gone."),
    @ApiResponse(
        responseCode = "409",
        description =
            "TRADE_ROUTE_FLIGHT_RUNNING, TRADE_ROUTE_FLIGHT_START_USED or"
                + " TRADE_ROUTE_BASE_NOT_USABLE."),
    @ApiResponse(responseCode = "503", description = "The jobs cannot be read right now.")
  })
  public MemberFlight startFlight(
      @Valid @RequestBody FlightStartRequest request,
      @Parameter(
              description = "The kind of device: PHONE or DESKTOP; anything else counts as none.")
          @RequestHeader(name = FlightDevice.HEADER, required = false)
          @Nullable
          String device,
      @CurrentUserId UUID memberId) {
    return starting.start(writerOf(memberId, device), request);
  }

  /**
   * Moves the convoy one step.
   *
   * @param flightId the flight
   * @param request the step it is at, the one to take and the counter of the steps
   * @param device the kind of device the page names, or {@code null}
   * @param memberId the caller
   * @return the flight
   */
  @PostMapping("/{flightId}/position")
  @Operation(
      summary = "Move the convoy one step.",
      description = "A step that is taken already answers 200 and changes nothing.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The flight."),
    @ApiResponse(
        responseCode = "400",
        description = "Validation failed, or TRADE_ROUTE_POSITION_INVALID."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(
        responseCode = "403",
        description = "The caller is no member or may only watch the flight."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off or the caller flies no such route."),
    @ApiResponse(
        responseCode = "409",
        description = "The convoy is at another step or its step counter is stale.")
  })
  public MemberFlight moveFlight(
      @PathVariable UUID flightId,
      @Valid @RequestBody FlightStepRequest request,
      @Parameter(
              description = "The kind of device: PHONE or DESKTOP; anything else counts as none.")
          @RequestHeader(name = FlightDevice.HEADER, required = false)
          @Nullable
          String device,
      @CurrentUserId UUID memberId) {
    return progress.step(writerOf(memberId, device), flightId, request);
  }

  /**
   * Ticks or unticks a loading job.
   *
   * @param flightId the flight
   * @param loadingId the loading job
   * @param request what was traded and the version of the job the caller sees
   * @param device the kind of device the page names, or {@code null}
   * @param memberId the caller
   * @return the flight with what a new plan of the rest changed
   */
  @PutMapping("/{flightId}/loading-jobs/{loadingId}")
  @Operation(
      summary = "Tick or untick a loading job.",
      description = "A quantity or price other than planned plans the rest anew in the same step.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The flight."),
    @ApiResponse(
        responseCode = "400",
        description =
            "Validation failed, TRADE_ROUTE_POSITION_INVALID or TRADE_ROUTE_TICK_OUT_OF_BOUNDS."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(
        responseCode = "403",
        description = "The caller is no member or may only watch the flight."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off, or there is no such flight or loading job."),
    @ApiResponse(responseCode = "409", description = "The version is stale."),
    @ApiResponse(responseCode = "429", description = "TRADE_ROUTE_BUDGET_EXCEEDED.")
  })
  public MemberFlight tickLoadingJob(
      @PathVariable UUID flightId,
      @PathVariable UUID loadingId,
      @Valid @RequestBody FlightTickRequest request,
      @Parameter(
              description = "The kind of device: PHONE or DESKTOP; anything else counts as none.")
          @RequestHeader(name = FlightDevice.HEADER, required = false)
          @Nullable
          String device,
      @CurrentUserId UUID memberId) {
    return progress.tick(writerOf(memberId, device), flightId, loadingId, request);
  }

  /**
   * Replaces the marks of the flight.
   *
   * @param flightId the flight
   * @param request all marks and the route counter the caller sees
   * @param device the kind of device the page names, or {@code null}
   * @param memberId the caller
   * @return the flight
   */
  @PutMapping("/{flightId}/marks")
  @Operation(
      summary = "Replace the marks of the flight.",
      description = "The plan stays until an edit job computes another one.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The flight."),
    @ApiResponse(
        responseCode = "400",
        description = "Validation failed, or TRADE_ROUTE_MARK_INVALID."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(
        responseCode = "403",
        description = "The caller is no member or may only watch the flight."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off or the caller flies no such route."),
    @ApiResponse(responseCode = "409", description = "The routeCounter is stale.")
  })
  public MemberFlight markFlight(
      @PathVariable UUID flightId,
      @Valid @RequestBody FlightMarksRequest request,
      @Parameter(
              description = "The kind of device: PHONE or DESKTOP; anything else counts as none.")
          @RequestHeader(name = FlightDevice.HEADER, required = false)
          @Nullable
          String device,
      @CurrentUserId UUID memberId) {
    return changes.mark(writerOf(memberId, device), flightId, request);
  }

  /**
   * Takes the last edit back.
   *
   * @param flightId the flight
   * @param request the route counter the caller sees
   * @param device the kind of device the page names, or {@code null}
   * @param memberId the caller
   * @return the flight
   */
  @PostMapping("/{flightId}/undo")
  @Operation(summary = "Take the last edit since the last tick back.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The flight."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(
        responseCode = "403",
        description = "The caller is no member or may only watch the flight."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off or the caller flies no such route."),
    @ApiResponse(responseCode = "409", description = "The routeCounter is stale.")
  })
  public MemberFlight undoFlightEdit(
      @PathVariable UUID flightId,
      @Valid @RequestBody FlightWriteRequest request,
      @Parameter(
              description = "The kind of device: PHONE or DESKTOP; anything else counts as none.")
          @RequestHeader(name = FlightDevice.HEADER, required = false)
          @Nullable
          String device,
      @CurrentUserId UUID memberId) {
    return changes.undo(writerOf(memberId, device), flightId, request.routeCounter());
  }

  /**
   * Repeats the last undone edit.
   *
   * @param flightId the flight
   * @param request the route counter the caller sees
   * @param device the kind of device the page names, or {@code null}
   * @param memberId the caller
   * @return the flight
   */
  @PostMapping("/{flightId}/redo")
  @Operation(summary = "Repeat the last undone edit.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The flight."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(
        responseCode = "403",
        description = "The caller is no member or may only watch the flight."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off or the caller flies no such route."),
    @ApiResponse(responseCode = "409", description = "The routeCounter is stale.")
  })
  public MemberFlight redoFlightEdit(
      @PathVariable UUID flightId,
      @Valid @RequestBody FlightWriteRequest request,
      @Parameter(
              description = "The kind of device: PHONE or DESKTOP; anything else counts as none.")
          @RequestHeader(name = FlightDevice.HEADER, required = false)
          @Nullable
          String device,
      @CurrentUserId UUID memberId) {
    return changes.redo(writerOf(memberId, device), flightId, request.routeCounter());
  }

  /**
   * Takes over what the caller's ships can do today.
   *
   * @param flightId the flight
   * @param request the route counter the caller sees
   * @param device the kind of device the page names, or {@code null}
   * @param memberId the caller
   * @return the flight with what the new plan of the rest changed
   */
  @PostMapping("/{flightId}/ships")
  @Operation(summary = "Take over the present values of the ships and plan the rest anew.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The flight."),
    @ApiResponse(
        responseCode = "400",
        description = "Validation failed, or a ship cannot fly a trade route any more."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(
        responseCode = "403",
        description = "The caller is no member or may only watch the flight."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off or the caller flies no such route."),
    @ApiResponse(
        responseCode = "409",
        description =
            "The routeCounter is stale, TRADE_ROUTE_FLIGHT_CARGO_ABOARD or"
                + " TRADE_ROUTE_BASE_NOT_USABLE."),
    @ApiResponse(responseCode = "429", description = "TRADE_ROUTE_BUDGET_EXCEEDED.")
  })
  public MemberFlight takeFlightShips(
      @PathVariable UUID flightId,
      @Valid @RequestBody FlightWriteRequest request,
      @Parameter(
              description = "The kind of device: PHONE or DESKTOP; anything else counts as none.")
          @RequestHeader(name = FlightDevice.HEADER, required = false)
          @Nullable
          String device,
      @CurrentUserId UUID memberId) {
    return changes.takeShips(writerOf(memberId, device), flightId, request.routeCounter());
  }

  /**
   * Completes the flight at its last stop.
   *
   * @param flightId the flight
   * @param request the route counter the caller sees
   * @param memberId the caller
   * @return the flight's entry in the caller's history
   */
  @PostMapping("/{flightId}/finish")
  @Operation(summary = "Complete the flight at its last stop.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The flight's entry in the history."),
    @ApiResponse(
        responseCode = "400",
        description = "Validation failed, or TRADE_ROUTE_POSITION_INVALID."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(
        responseCode = "403",
        description = "The caller is no member or may only watch the flight."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off or the caller flies no such route."),
    @ApiResponse(responseCode = "409", description = "The routeCounter is stale.")
  })
  public FlightEnded finishFlight(
      @PathVariable UUID flightId,
      @Valid @RequestBody FlightWriteRequest request,
      @CurrentUserId UUID memberId) {
    return new FlightEnded(ending.finish(ownerOf(memberId), flightId, request.routeCounter()));
  }

  /**
   * Gives the flight up.
   *
   * @param flightId the flight
   * @param request the route counter the caller sees
   * @param memberId the caller
   * @return the flight's entry in the caller's history
   */
  @PostMapping("/{flightId}/abandon")
  @Operation(summary = "Give the flight up.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The flight's entry in the history."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(
        responseCode = "403",
        description = "The caller is no member or may only watch the flight."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off or the caller flies no such route."),
    @ApiResponse(responseCode = "409", description = "The routeCounter is stale.")
  })
  public FlightEnded abandonFlight(
      @PathVariable UUID flightId,
      @Valid @RequestBody FlightWriteRequest request,
      @CurrentUserId UUID memberId) {
    return new FlightEnded(ending.abandon(ownerOf(memberId), flightId, request.routeCounter()));
  }

  private static FlightWriter writerOf(UUID memberId, @Nullable String device) {
    return new FlightWriter(ownerOf(memberId), FlightDevice.of(device));
  }

  private static JobOwner ownerOf(UUID memberId) {
    return new JobOwner(memberId, RouteJobChannel.WEB);
  }
}
