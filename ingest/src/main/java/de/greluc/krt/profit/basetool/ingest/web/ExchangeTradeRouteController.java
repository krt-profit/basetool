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

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** Relays the reads a trade-route request is built from (REQ-TXCH-007, REQ-TXCH-008). */
@RestController
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ExchangeTradeRouteController {

  static final String CATALOG_SCHEMA = "trade-route-catalog.schema.json";
  static final String SETTINGS_SCHEMA = "trade-route-settings.schema.json";

  /** How long a client may use the catalogue without asking again. */
  static final String CATALOG_CACHE_CONTROL = "private, max-age=300";

  private static final String ROUTES = "/trade-routes";
  private static final String CATALOG = "/catalog";
  private static final String SETTINGS = "/settings";

  /** The catalogue's member that names its version, and so the {@code ETag}. */
  private static final String DATA_VERSION = "dataVersion";

  private final ExchangeRelayResponses responses;

  /**
   * Relays the catalogue of the trade routes.
   *
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @return the catalogue under its data version as {@code ETag}, {@code 304} or a problem
   */
  @GetMapping(TRADE_ROUTES_PATH + CATALOG)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> catalog(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch) {
    ResponseEntity<?> answer =
        responses.read(ROUTES + CATALOG, CATALOG_SCHEMA, request, acceptLanguage);
    return answer.getStatusCode().is2xxSuccessful() && answer.getBody() instanceof JsonNode body
        ? CatalogSnapshots.tagged(
            body, body.get(DATA_VERSION).stringValue(), ifNoneMatch, CATALOG_CACHE_CONTROL)
        : answer;
  }

  /**
   * Relays the member's stop overheads and convoy surcharges.
   *
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the times or a problem
   */
  @GetMapping(TRADE_ROUTES_PATH + SETTINGS)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> settings(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.read(ROUTES + SETTINGS, SETTINGS_SCHEMA, request, acceptLanguage);
  }
}
