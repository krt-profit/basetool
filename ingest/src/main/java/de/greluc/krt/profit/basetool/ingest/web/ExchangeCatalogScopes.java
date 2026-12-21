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

import de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes;
import de.greluc.krt.profit.basetool.ingest.gate.CatalogScopeTransition;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Holds {@code catalog/locations} and {@code catalog/resolve} to the read scope of the catalogue
 * domain they serve (REQ-CATX-028): the starmap's for the locations, the one of the domain the
 * resolve's {@code kind} resolves for a resolve. Until the end of the scope transition any other
 * usable capability still admits them, and each such use is counted.
 */
@Component
@RequiredArgsConstructor
class ExchangeCatalogScopes {

  /** The read scope {@code catalog/locations} needs. */
  static final String LOCATIONS_SCOPE = "exchange.catalog.starmap.read";

  private final CatalogScopeTransition transition;
  private final ExchangeRefusals refusals;
  private final ExchangeRelayResponses responses;

  /**
   * Admits a read of the locations.
   *
   * @param request the admitted request
   * @return {@code 403 SCOPE_MISSING}, or {@code null} when the read may run
   */
  @Nullable
  ResponseEntity<?> admitLocations(@NotNull HttpServletRequest request) {
    return admit(LOCATIONS_SCOPE, CatalogScopeTransition.ROUTE_LOCATIONS, request);
  }

  /**
   * Admits a resolve; a missing or unknown {@code kind} is left to the schema check.
   *
   * @param body the resolve request as sent
   * @param request the admitted request
   * @return {@code 403 SCOPE_MISSING}, or {@code null} when the resolve may go on
   */
  @Nullable
  ResponseEntity<?> admitResolve(@NotNull JsonNode body, @NotNull HttpServletRequest request) {
    JsonNode kind = body.get("kind");
    String scope =
        ExchangeRoutes.resolveScope(kind != null && kind.isString() ? kind.stringValue() : null);
    return scope == null ? null : admit(scope, CatalogScopeTransition.ROUTE_RESOLVE, request);
  }

  /**
   * Decides one request against the domain scope and the transition.
   *
   * @param scope the read scope the request needs
   * @param route the transition counter's {@code route} label
   * @param request the admitted request
   * @return {@code 403 SCOPE_MISSING}, or {@code null} when the request may go on
   */
  @Nullable
  private ResponseEntity<?> admit(
      @NotNull String scope, @NotNull String route, @NotNull HttpServletRequest request) {
    ExchangeRequestContext context = ExchangeRequestContext.of(request);
    if (context == null) {
      return responses.failed();
    }
    CatalogScopeTransition.Admission admission =
        transition.admit(scope, context.capabilities(), context.clientId(), route);
    if (admission != CatalogScopeTransition.Admission.REFUSED) {
      return null;
    }
    refusals.count(ExchangeRefusals.SCOPE_MISSING, context.clientId());
    return responses.scopeMissing();
  }
}
