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

/** Relays the reads and writes of the member's saved trade routes (REQ-TXCH-017). */
@RestController
@RequestMapping(TRADE_ROUTES_PATH + ExchangeSavedTradeRouteController.SAVED_ROUTES)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ExchangeSavedTradeRouteController {

  static final String SAVED_ROUTES = "/saved-routes";

  private static final String BACKEND = "/trade-routes" + SAVED_ROUTES;
  private static final String LIST_SCHEMA = "saved-trade-route-list.schema.json";
  private static final String ROUTE_SCHEMA = "saved-trade-route.schema.json";
  private static final String WRITE_SCHEMA = "saved-trade-route-write.schema.json#/$defs/";
  private static final String WRITTEN = "written";

  private final ExchangeRelayResponses responses;

  /**
   * Relays the list of the member's saved routes.
   *
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the routes, or a problem
   */
  @GetMapping
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> list(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.read(BACKEND, LIST_SCHEMA, request, acceptLanguage);
  }

  /**
   * Relays one saved route.
   *
   * @param id the route's id as the path carries it
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the route, or a problem
   */
  @GetMapping("/{id}")
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> read(
      @NotNull @PathVariable String id,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return malformed(id)
        ? invalidId()
        : responses.read(BACKEND + "/" + id, ROUTE_SCHEMA, request, acceptLanguage);
  }

  /**
   * Relays the save of a route a job found.
   *
   * @param body the job's route and the label
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 201} with the saved route, or a problem
   */
  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> save(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.body(
        HttpMethod.POST,
        body,
        WRITE_SCHEMA + "create",
        BACKEND,
        WRITE_SCHEMA + WRITTEN,
        HttpStatus.CREATED,
        request,
        acceptLanguage);
  }

  /**
   * Relays a new name and note.
   *
   * @param id the route's id as the path carries it
   * @param body the change
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the route after the change, or a problem
   */
  @PostMapping(path = "/{id}/label", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> changeLabel(
      @NotNull @PathVariable String id,
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return changed(id, "label", WRITTEN, body, request, acceptLanguage);
  }

  /**
   * Relays the replacement of a route's content.
   *
   * @param id the route's id as the path carries it
   * @param body the change
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the route after the change, or a problem
   */
  @PostMapping(path = "/{id}/content", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> replaceContent(
      @NotNull @PathVariable String id,
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return changed(id, "content", WRITTEN, body, request, acceptLanguage);
  }

  /**
   * Relays a deletion.
   *
   * @param id the route's id as the path carries it
   * @param body the change
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the id the route had, or a problem
   */
  @PostMapping(path = "/{id}/delete", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> delete(
      @NotNull @PathVariable String id,
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return changed(id, "delete", "deleted", body, request, acceptLanguage);
  }

  private @NotNull ResponseEntity<?> changed(
      @NotNull String id,
      @NotNull String change,
      @NotNull String answer,
      @NotNull JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    return malformed(id)
        ? invalidId()
        : responses.body(
            HttpMethod.POST,
            body,
            WRITE_SCHEMA + change,
            BACKEND + "/" + id + "/" + change,
            WRITE_SCHEMA + answer,
            request,
            acceptLanguage);
  }

  private static boolean malformed(@NotNull String id) {
    return !ExchangeController.UUID_SHAPE.matcher(id).matches();
  }

  private @NotNull ResponseEntity<?> invalidId() {
    return responses.schemaInvalid(
        List.of(new ExchangeSchemas.Violation("/id", "must be a saved route's id")));
  }
}
