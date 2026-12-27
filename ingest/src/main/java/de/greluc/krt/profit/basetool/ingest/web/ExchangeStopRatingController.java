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

/** Relays the stop ratings and the member's own reports (REQ-TXCH-017). */
@RestController
@RequestMapping(TRADE_ROUTES_PATH + ExchangeStopRatingController.STOP_RATINGS)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ExchangeStopRatingController {

  static final String STOP_RATINGS = "/stop-ratings";

  private static final String BACKEND = "/trade-routes" + STOP_RATINGS;
  private static final String AGGREGATES_SCHEMA = "stop-ratings.schema.json";
  private static final String REPORTS_SCHEMA = "stop-rating-reports.schema.json";
  private static final String WRITE_SCHEMA = "stop-rating-write.schema.json#/$defs/";

  private final ExchangeRelayResponses responses;

  /**
   * Relays the aggregates.
   *
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the aggregates, or a problem
   */
  @GetMapping
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> aggregates(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.read(BACKEND, AGGREGATES_SCHEMA, request, acceptLanguage);
  }

  /**
   * Relays the member's own reports.
   *
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the reports, or a problem
   */
  @GetMapping("/mine")
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> own(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.read(BACKEND + "/mine", REPORTS_SCHEMA, request, acceptLanguage);
  }

  /**
   * Relays a report.
   *
   * @param body what the member observed
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the stored report, or a problem
   */
  @PostMapping(path = "/reports", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> report(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.body(
        HttpMethod.POST,
        body,
        WRITE_SCHEMA + "report",
        BACKEND + "/reports",
        WRITE_SCHEMA + "reported",
        request,
        acceptLanguage);
  }

  /**
   * Relays the deletion of a report.
   *
   * @param id the report's id as the path carries it
   * @param body an empty object
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the id the report had, or a problem
   */
  @PostMapping(path = "/reports/{id}/delete", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> delete(
      @NotNull @PathVariable String id,
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    if (!ExchangeController.UUID_SHAPE.matcher(id).matches()) {
      return responses.schemaInvalid(
          List.of(new ExchangeSchemas.Violation("/id", "must be a report's id")));
    }
    return responses.body(
        HttpMethod.POST,
        body,
        WRITE_SCHEMA + "delete",
        BACKEND + "/reports/" + id + "/delete",
        WRITE_SCHEMA + "deleted",
        request,
        acceptLanguage);
  }
}
