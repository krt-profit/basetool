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

import de.greluc.krt.profit.basetool.frontend.traderoute.client.FlightBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.FlightDevice;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightMarksRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightStartRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightStepRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightTickRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightWriteRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteLabel;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Relays the member's flight and the ended ones (REQ-TRADE-133, REQ-TRADE-150). The backend checks.
 */
@Slf4j
@RestController
@RequestMapping("/api/proxy/trade-routes")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER', 'ADMIN')")
public class FlightProxyController {

  private final FlightBackendClient flights;

  /**
   * Reads the flight the member flies.
   *
   * @return the flight, {@code 204} for a member who flies nothing, or the backend's failure
   */
  @GetMapping("/flight")
  @NotNull
  public ResponseEntity<Object> current() {
    return relay(
        log,
        "Reading the flight",
        () ->
            flights
                .current()
                .<ResponseEntity<Object>>map(
                    flight -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(flight))
                .orElseGet(
                    () -> ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build()));
  }

  /**
   * Starts a flight on a computed route.
   *
   * @param request the job's route, what it was opened from and the flight it replaces
   * @param device the kind of device it comes from, or {@code null}
   * @return the flight, or the backend's refusal
   */
  @PostMapping("/flight")
  @NotNull
  public ResponseEntity<Object> start(
      @RequestBody @NotNull FlightStartRequest request,
      @RequestHeader(name = FlightDevice.HEADER, required = false) @Nullable FlightDevice device) {
    return relay(
        log,
        "Starting a flight",
        () -> ResponseEntity.status(HttpStatus.CREATED).body(flights.start(request, device)));
  }

  /**
   * Moves the convoy one step.
   *
   * @param flightId the flight
   * @param request the step it is at and the one to take
   * @param device the kind of device it comes from, or {@code null}
   * @return the flight, or the backend's refusal
   */
  @PostMapping("/flight/{flightId}/position")
  @NotNull
  public ResponseEntity<Object> move(
      @PathVariable @NotNull UUID flightId,
      @RequestBody @NotNull FlightStepRequest request,
      @RequestHeader(name = FlightDevice.HEADER, required = false) @Nullable FlightDevice device) {
    return answer("Moving the flight", () -> flights.move(flightId, request, device));
  }

  /**
   * Ticks or unticks a loading job.
   *
   * @param flightId the flight
   * @param loadingId the loading job
   * @param request what was traded and the version the page last saw
   * @param device the kind of device it comes from, or {@code null}
   * @return the flight with what a new plan of the rest changed, or the backend's refusal
   */
  @PutMapping("/flight/{flightId}/loading-jobs/{loadingId}")
  @NotNull
  public ResponseEntity<Object> tick(
      @PathVariable @NotNull UUID flightId,
      @PathVariable @NotNull UUID loadingId,
      @RequestBody @NotNull FlightTickRequest request,
      @RequestHeader(name = FlightDevice.HEADER, required = false) @Nullable FlightDevice device) {
    return answer(
        "Ticking a loading job", () -> flights.tick(flightId, loadingId, request, device));
  }

  /**
   * Replaces the marks of the flight.
   *
   * @param flightId the flight
   * @param request all marks and the route counter the page last saw
   * @param device the kind of device it comes from, or {@code null}
   * @return the flight, or the backend's refusal
   */
  @PutMapping("/flight/{flightId}/marks")
  @NotNull
  public ResponseEntity<Object> mark(
      @PathVariable @NotNull UUID flightId,
      @RequestBody @NotNull FlightMarksRequest request,
      @RequestHeader(name = FlightDevice.HEADER, required = false) @Nullable FlightDevice device) {
    return answer("Marking the flight", () -> flights.mark(flightId, request, device));
  }

  /**
   * Takes the last edit back.
   *
   * @param flightId the flight
   * @param request the route counter the page last saw
   * @param device the kind of device it comes from, or {@code null}
   * @return the flight, or the backend's refusal
   */
  @PostMapping("/flight/{flightId}/undo")
  @NotNull
  public ResponseEntity<Object> undo(
      @PathVariable @NotNull UUID flightId,
      @RequestBody @NotNull FlightWriteRequest request,
      @RequestHeader(name = FlightDevice.HEADER, required = false) @Nullable FlightDevice device) {
    return answer("Taking a flight edit back", () -> flights.undo(flightId, request, device));
  }

  /**
   * Repeats the last undone edit.
   *
   * @param flightId the flight
   * @param request the route counter the page last saw
   * @param device the kind of device it comes from, or {@code null}
   * @return the flight, or the backend's refusal
   */
  @PostMapping("/flight/{flightId}/redo")
  @NotNull
  public ResponseEntity<Object> redo(
      @PathVariable @NotNull UUID flightId,
      @RequestBody @NotNull FlightWriteRequest request,
      @RequestHeader(name = FlightDevice.HEADER, required = false) @Nullable FlightDevice device) {
    return answer("Repeating a flight edit", () -> flights.redo(flightId, request, device));
  }

  /**
   * Takes over what the member's ships can do today.
   *
   * @param flightId the flight
   * @param request the route counter the page last saw
   * @param device the kind of device it comes from, or {@code null}
   * @return the flight with what the new plan of the rest changed, or the backend's refusal
   */
  @PostMapping("/flight/{flightId}/ships")
  @NotNull
  public ResponseEntity<Object> takeShips(
      @PathVariable @NotNull UUID flightId,
      @RequestBody @NotNull FlightWriteRequest request,
      @RequestHeader(name = FlightDevice.HEADER, required = false) @Nullable FlightDevice device) {
    return answer(
        "Updating the ships of the flight", () -> flights.takeShips(flightId, request, device));
  }

  /**
   * Completes the flight at its last stop.
   *
   * @param flightId the flight
   * @param request the route counter the page last saw
   * @param device the kind of device it comes from, or {@code null}
   * @return the entry in the flight history, or the backend's refusal
   */
  @PostMapping("/flight/{flightId}/finish")
  @NotNull
  public ResponseEntity<Object> finish(
      @PathVariable @NotNull UUID flightId,
      @RequestBody @NotNull FlightWriteRequest request,
      @RequestHeader(name = FlightDevice.HEADER, required = false) @Nullable FlightDevice device) {
    return answer("Finishing the flight", () -> flights.finish(flightId, request, device));
  }

  /**
   * Gives the flight up.
   *
   * @param flightId the flight
   * @param request the route counter the page last saw
   * @param device the kind of device it comes from, or {@code null}
   * @return the entry in the flight history, or the backend's refusal
   */
  @PostMapping("/flight/{flightId}/abandon")
  @NotNull
  public ResponseEntity<Object> abandon(
      @PathVariable @NotNull UUID flightId,
      @RequestBody @NotNull FlightWriteRequest request,
      @RequestHeader(name = FlightDevice.HEADER, required = false) @Nullable FlightDevice device) {
    return answer("Abandoning the flight", () -> flights.abandon(flightId, request, device));
  }

  /**
   * Lists the member's ended flights.
   *
   * @return the entries, or the backend's failure
   */
  @GetMapping("/flight-history")
  @NotNull
  public ResponseEntity<Object> ended() {
    return answer("Listing the ended flights", flights::ended);
  }

  /**
   * Reads an ended flight with what was traded.
   *
   * @param entryId the entry
   * @return the ended flight, or the backend's failure
   */
  @GetMapping("/flight-history/{entryId}")
  @NotNull
  public ResponseEntity<Object> ended(@PathVariable @NotNull UUID entryId) {
    return answer("Reading an ended flight", () -> flights.ended(entryId));
  }

  /**
   * Deletes an ended flight for good.
   *
   * @param entryId the entry
   * @return no content, or the backend's refusal
   */
  @DeleteMapping("/flight-history/{entryId}")
  @NotNull
  public ResponseEntity<Object> delete(@PathVariable @NotNull UUID entryId) {
    return done("Deleting an ended flight", () -> flights.delete(entryId));
  }

  /**
   * Plans the cargo of an ended flight's stops on today's data. No flight starts (REQ-TRADE-151).
   *
   * @param entryId the entry
   * @return the job, or the backend's refusal with its {@code Retry-After}
   */
  @PostMapping("/flight-history/{entryId}/replan")
  @NotNull
  public ResponseEntity<Object> replan(@PathVariable @NotNull UUID entryId) {
    return relay(
        log,
        "Planning an ended flight anew",
        () -> ResponseEntity.status(HttpStatus.ACCEPTED).body(flights.replan(entryId)));
  }

  /**
   * Saves the final route of an ended flight.
   *
   * @param entryId the entry
   * @param label what the member calls the route
   * @return the saved route, or the backend's refusal
   */
  @PostMapping("/flight-history/{entryId}/save")
  @NotNull
  public ResponseEntity<Object> save(
      @PathVariable @NotNull UUID entryId, @RequestBody @NotNull SavedRouteLabel label) {
    return relay(
        log,
        "Saving the route of an ended flight",
        () -> ResponseEntity.status(HttpStatus.CREATED).body(flights.save(entryId, label)));
  }

  @NotNull
  private static ResponseEntity<Object> answer(
      @NotNull String operation, @NotNull Supplier<Object> call) {
    return relay(
        log,
        operation,
        () -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(call.get()));
  }

  @NotNull
  private static ResponseEntity<Object> done(@NotNull String operation, @NotNull Runnable call) {
    return relay(
        log,
        operation,
        () -> {
          call.run();
          return ResponseEntity.noContent().build();
        });
  }
}
