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
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightEnded;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightHistoryDetail;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightHistoryLine;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightMarksRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightStartRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightStepRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightTickRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightWriteRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MemberFlight;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RouteJob;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteLabel;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteSummary;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Typed backend client of the member's flight and the ended ones, over {@link BackendApiClient}.
 */
@Service
@RequiredArgsConstructor
public class FlightBackendClient {

  private static final String CURRENT = "/api/v1/trade-routes/flight";
  private static final String FLIGHT = CURRENT + "/{flightId}";

  /** The path variable of {@link #FLIGHT}. */
  private static final String FLIGHT_ID = "flightId";

  private static final String HISTORY = "/api/v1/trade-routes/flight-history";
  private static final String ENTRY = HISTORY + "/{entryId}";

  /** The problem code of a member who flies nothing. */
  private static final String NO_FLIGHT = "TRADE_ROUTE_NO_FLIGHT";

  private static final ParameterizedTypeReference<List<FlightHistoryLine>> LINES =
      new ParameterizedTypeReference<>() {};

  /** Sends every call through the one filter chain and error mapping. */
  private final BackendApiClient backendApiClient;

  /**
   * Reads the flight the member flies.
   *
   * @return the flight, empty for a member who flies nothing
   */
  @NotNull
  public Optional<MemberFlight> current() {
    try {
      return Optional.ofNullable(backendApiClient.get(CURRENT, MemberFlight.class));
    } catch (BackendServiceException e) {
      SectionFallback.rethrowHandOff(e);
      if (NO_FLIGHT.equals(e.getProblemCode())) {
        return Optional.empty();
      }
      throw e;
    }
  }

  /**
   * Starts a flight on a computed route.
   *
   * @param request the job's route, what it was opened from and the flight it replaces
   * @param device the kind of device it comes from, or {@code null}
   * @return the flight
   */
  public MemberFlight start(@NotNull FlightStartRequest request, @Nullable FlightDevice device) {
    return post(CURRENT, Map.of(), request, device);
  }

  /**
   * Moves the convoy one step.
   *
   * @param flightId the flight
   * @param request the step it is at and the one to take
   * @param device the kind of device it comes from, or {@code null}
   * @return the flight
   */
  public MemberFlight move(
      @NotNull UUID flightId, @NotNull FlightStepRequest request, @Nullable FlightDevice device) {
    return post(FLIGHT + "/position", Map.of(FLIGHT_ID, flightId), request, device);
  }

  /**
   * Ticks or unticks a loading job.
   *
   * @param flightId the flight
   * @param loadingId the loading job
   * @param request what was traded and the version the page last saw
   * @param device the kind of device it comes from, or {@code null}
   * @return the flight with what a new plan of the rest changed
   */
  public MemberFlight tick(
      @NotNull UUID flightId,
      @NotNull UUID loadingId,
      @NotNull FlightTickRequest request,
      @Nullable FlightDevice device) {
    return put(
        FLIGHT + "/loading-jobs/{loadingId}",
        Map.of(FLIGHT_ID, flightId, "loadingId", loadingId),
        request,
        device);
  }

  /**
   * Replaces the marks of the flight.
   *
   * @param flightId the flight
   * @param request all marks and the route counter the page last saw
   * @param device the kind of device it comes from, or {@code null}
   * @return the flight
   */
  public MemberFlight mark(
      @NotNull UUID flightId, @NotNull FlightMarksRequest request, @Nullable FlightDevice device) {
    return put(FLIGHT + "/marks", Map.of(FLIGHT_ID, flightId), request, device);
  }

  /**
   * Takes the last edit back.
   *
   * @param flightId the flight
   * @param request the route counter the page last saw
   * @param device the kind of device it comes from, or {@code null}
   * @return the flight
   */
  public MemberFlight undo(
      @NotNull UUID flightId, @NotNull FlightWriteRequest request, @Nullable FlightDevice device) {
    return post(FLIGHT + "/undo", Map.of(FLIGHT_ID, flightId), request, device);
  }

  /**
   * Repeats the last undone edit.
   *
   * @param flightId the flight
   * @param request the route counter the page last saw
   * @param device the kind of device it comes from, or {@code null}
   * @return the flight
   */
  public MemberFlight redo(
      @NotNull UUID flightId, @NotNull FlightWriteRequest request, @Nullable FlightDevice device) {
    return post(FLIGHT + "/redo", Map.of(FLIGHT_ID, flightId), request, device);
  }

  /**
   * Takes over what the member's ships can do today.
   *
   * @param flightId the flight
   * @param request the route counter the page last saw
   * @param device the kind of device it comes from, or {@code null}
   * @return the flight with what the new plan of the rest changed
   */
  public MemberFlight takeShips(
      @NotNull UUID flightId, @NotNull FlightWriteRequest request, @Nullable FlightDevice device) {
    return post(FLIGHT + "/ships", Map.of(FLIGHT_ID, flightId), request, device);
  }

  /**
   * Completes the flight at its last stop.
   *
   * @param flightId the flight
   * @param request the route counter the page last saw
   * @param device the kind of device it comes from, or {@code null}
   * @return its entry in the flight history
   */
  public FlightEnded finish(
      @NotNull UUID flightId, @NotNull FlightWriteRequest request, @Nullable FlightDevice device) {
    return end(FLIGHT + "/finish", flightId, request, device);
  }

  /**
   * Gives the flight up.
   *
   * @param flightId the flight
   * @param request the route counter the page last saw
   * @param device the kind of device it comes from, or {@code null}
   * @return its entry in the flight history
   */
  public FlightEnded abandon(
      @NotNull UUID flightId, @NotNull FlightWriteRequest request, @Nullable FlightDevice device) {
    return end(FLIGHT + "/abandon", flightId, request, device);
  }

  /**
   * Lists the member's ended flights.
   *
   * @return the entries, the last ended first
   */
  @NotNull
  public List<FlightHistoryLine> ended() {
    List<FlightHistoryLine> lines = backendApiClient.get(HISTORY, LINES);
    return lines == null ? List.of() : lines;
  }

  /**
   * Reads an ended flight with what was traded.
   *
   * @param entryId the entry
   * @return the ended flight
   */
  public FlightHistoryDetail ended(@NotNull UUID entryId) {
    return backendApiClient.get(ENTRY, FlightHistoryDetail.class, entryId);
  }

  /**
   * Deletes an ended flight for good.
   *
   * @param entryId the entry
   */
  public void delete(@NotNull UUID entryId) {
    backendApiClient.delete(ENTRY, Void.class, entryId);
  }

  /**
   * Plans the cargo of an ended flight's stops on today's data.
   *
   * @param entryId the entry
   * @return the job
   */
  public RouteJob replan(@NotNull UUID entryId) {
    return backendApiClient.post(ENTRY + "/replan", null, RouteJob.class, entryId);
  }

  /**
   * Saves the final route of an ended flight.
   *
   * @param entryId the entry
   * @param label what the member calls the route
   * @return the saved route
   */
  public SavedRouteSummary save(@NotNull UUID entryId, @NotNull SavedRouteLabel label) {
    return backendApiClient.post(ENTRY + "/save", label, SavedRouteSummary.class, entryId);
  }

  private MemberFlight post(
      @NotNull String uri,
      @NotNull Map<String, UUID> path,
      @NotNull Object request,
      @Nullable FlightDevice device) {
    return backendApiClient.execute(
        HttpMethod.POST,
        uri,
        client -> body(client.post().uri(uri, path), request, device),
        response -> response.bodyToMono(MemberFlight.class));
  }

  private FlightEnded end(
      @NotNull String uri,
      @NotNull UUID flightId,
      @NotNull FlightWriteRequest request,
      @Nullable FlightDevice device) {
    return backendApiClient.execute(
        HttpMethod.POST,
        uri,
        client -> body(client.post().uri(uri, flightId), request, device),
        response -> response.bodyToMono(FlightEnded.class));
  }

  private MemberFlight put(
      @NotNull String uri,
      @NotNull Map<String, UUID> path,
      @NotNull Object request,
      @Nullable FlightDevice device) {
    return backendApiClient.execute(
        HttpMethod.PUT,
        uri,
        client -> body(client.put().uri(uri, path), request, device),
        response -> response.bodyToMono(MemberFlight.class));
  }

  private static WebClient.RequestHeadersSpec<?> body(
      @NotNull WebClient.RequestBodySpec spec,
      @NotNull Object request,
      @Nullable FlightDevice device) {
    return spec.headers(FlightDevice.header(device)).bodyValue(request);
  }
}
