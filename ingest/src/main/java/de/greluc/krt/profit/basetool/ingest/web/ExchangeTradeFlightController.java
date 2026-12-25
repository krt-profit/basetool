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

package de.greluc.krt.profit.basetool.ingest.web;

import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.TRADE_ROUTES_PATH;

import de.greluc.krt.profit.basetool.ingest.contract.ExchangeSchemas;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** Relays the member's personal trade-route flight and its history (REQ-TXCH-018). */
@RestController
@RequestMapping(TRADE_ROUTES_PATH + ExchangeTradeFlightController.FLIGHT)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ExchangeTradeFlightController {

  static final String FLIGHT = "/flight";

  /** The answer holds the member's own money: only their client keeps it, and asks each time. */
  static final String CACHE_CONTROL = "private, no-cache";

  private static final String BACKEND = "/trade-routes" + FLIGHT;
  private static final String FLIGHT_SCHEMA = "trade-route-flight.schema.json";
  private static final String HISTORY_SCHEMA = "trade-route-flight-history.schema.json";
  private static final String WRITE_SCHEMA = "trade-route-flight-write.schema.json#/$defs/";
  private static final String ENTRY = WRITE_SCHEMA + "entry";
  private static final String COUNTER = "counter";

  private final ExchangeRelayResponses responses;

  /**
   * Relays the running flight under a strong entity tag.
   *
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @param ifNoneMatch the entity tags the client holds
   * @return the flight, {@code 304}, or a problem
   */
  @GetMapping
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> read(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch) {
    ResponseEntity<?> answer = responses.read(BACKEND, FLIGHT_SCHEMA, request, acceptLanguage);
    return answer.getStatusCode().is2xxSuccessful() && answer.getBody() instanceof JsonNode body
        ? CatalogSnapshots.tagged(body, digestOf(body), ifNoneMatch, CACHE_CONTROL)
        : answer;
  }

  /**
   * Relays the ended flights.
   *
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the flights, or a problem
   */
  @GetMapping("/history")
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> history(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.read(BACKEND + "/history", HISTORY_SCHEMA, request, acceptLanguage);
  }

  /**
   * Relays the start of a flight.
   *
   * @param body the job's route
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 201} with the flight, or a problem
   */
  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> start(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.body(
        HttpMethod.POST,
        body,
        WRITE_SCHEMA + "start",
        BACKEND,
        FLIGHT_SCHEMA,
        HttpStatus.CREATED,
        request,
        acceptLanguage);
  }

  /**
   * Relays a tick of a loading job.
   *
   * @param id the loading job's id as the path carries it
   * @param body the change
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 200} with the flight, or a problem
   */
  @PostMapping(path = "/loading-jobs/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> tick(
      @NotNull @PathVariable String id,
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return malformed(id)
        ? invalidId("must be a loading job's id")
        : changed("/loading-jobs/" + id, "tick", FLIGHT_SCHEMA, body, request, acceptLanguage);
  }

  /**
   * Relays a step of the convoy.
   *
   * @param body the change
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 200} with the flight, or a problem
   */
  @PostMapping(path = "/position", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> move(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return changed("/position", "position", FLIGHT_SCHEMA, body, request, acceptLanguage);
  }

  /**
   * Relays the marks of the flight.
   *
   * @param body the change
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 200} with the flight, or a problem
   */
  @PostMapping(path = "/marks", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> mark(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return changed("/marks", "marks", FLIGHT_SCHEMA, body, request, acceptLanguage);
  }

  /**
   * Relays taking back an edit.
   *
   * @param body the change
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 200} with the flight, or a problem
   */
  @PostMapping(path = "/undo", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> undo(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return changed("/undo", COUNTER, FLIGHT_SCHEMA, body, request, acceptLanguage);
  }

  /**
   * Relays the repetition of an edit.
   *
   * @param body the change
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 200} with the flight, or a problem
   */
  @PostMapping(path = "/redo", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> redo(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return changed("/redo", COUNTER, FLIGHT_SCHEMA, body, request, acceptLanguage);
  }

  /**
   * Relays the end of the flight at its last stop.
   *
   * @param body the change
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 200} with the entry of the history, or a problem
   */
  @PostMapping(path = "/finish", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> finish(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return changed("/finish", COUNTER, ENTRY, body, request, acceptLanguage);
  }

  /**
   * Relays giving the flight up.
   *
   * @param body the change
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 200} with the entry of the history, or a problem
   */
  @PostMapping(path = "/abandon", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> abandon(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return changed("/abandon", COUNTER, ENTRY, body, request, acceptLanguage);
  }

  /**
   * Relays the deletion of an ended flight.
   *
   * @param id the entry's id as the path carries it
   * @param body the empty body
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 200} with the id the entry had, or a problem
   */
  @PostMapping(path = "/history/{id}/delete", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> deleteEnded(
      @NotNull @PathVariable String id,
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return malformed(id)
        ? invalidId("must be an ended flight's id")
        : changed("/history/" + id + "/delete", "delete", ENTRY, body, request, acceptLanguage);
  }

  private @NotNull ResponseEntity<?> changed(
      @NotNull String path,
      @NotNull String definition,
      @NotNull String answerSchema,
      @NotNull JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    return responses.body(
        HttpMethod.POST,
        body,
        WRITE_SCHEMA + definition,
        BACKEND + path,
        answerSchema,
        request,
        acceptLanguage);
  }

  private static @NotNull String digestOf(@NotNull JsonNode body) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(body.toString().getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is unavailable", e);
    }
  }

  private static boolean malformed(@NotNull String id) {
    return !ExchangeController.UUID_SHAPE.matcher(id).matches();
  }

  private @NotNull ResponseEntity<?> invalidId(@NotNull String message) {
    return responses.schemaInvalid(List.of(new ExchangeSchemas.Violation("/id", message)));
  }
}
