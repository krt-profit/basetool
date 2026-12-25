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

import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.GATEWAY;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.MEMBER_LOADOUTS;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.NOTES;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.RESOLVED;

import de.greluc.krt.profit.basetool.ingest.contract.ExchangeSchemas;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The member's loadout feed (REQ-LXCH-003), relayed to the backend and checked against the loadout
 * page's schema. The route scope {@code exchange.loadouts.read} is checked by the gate before the
 * handler runs.
 */
@RestController
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ExchangeLoadoutController {

  /** The page schema of the loadout feed. */
  static final String LOADOUT_PAGE = "page.schema.json#/$defs/loadoutPage";

  /** The schema of a resolved loadout. */
  static final String RESOLVED_LOADOUT = "resolved-loadout.schema.json";

  /** The schema of a loadout's notes. */
  static final String LOADOUT_NOTES = "loadout-notes.schema.json";

  /** What a path without a loadout's id violates. */
  static final List<ExchangeSchemas.Violation> NO_LOADOUT_ID =
      List.of(new ExchangeSchemas.Violation("/id", "must be a loadout id"));

  /** The largest page of the loadout feed. */
  static final int MAX_LOADOUTS = 100;

  /** Relays a page and turns the backend's answer or a refusal into the client's. */
  private final ExchangeRelayResponses responses;

  /**
   * Returns a snapshot page of the member's loadouts, or with {@code cursor} the changes since it.
   *
   * @param cursor the cursor of the last page, or {@code null} for a new snapshot
   * @param limit the page size, 1 to {@value #MAX_LOADOUTS}, or {@code null} for the default
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @GetMapping(GATEWAY + MEMBER_LOADOUTS)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> loadouts(
      @Nullable @RequestParam(required = false) String cursor,
      @Nullable @RequestParam(required = false) String limit,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.page(
        MEMBER_LOADOUTS,
        LOADOUT_PAGE,
        _ -> {},
        cursor,
        limit,
        MAX_LOADOUTS,
        request,
        acceptLanguage);
  }

  /**
   * Returns one of the member's loadouts with the part that counts on every slot (REQ-LXCH-004).
   *
   * @param id the loadout's id
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the resolved loadout or a problem
   */
  @GetMapping(GATEWAY + MEMBER_LOADOUTS + "/{id}" + RESOLVED)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> resolvedLoadout(
      @NotNull @PathVariable String id,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return one(id, RESOLVED, RESOLVED_LOADOUT, request, acceptLanguage);
  }

  /**
   * Returns the member's private notes on one loadout (REQ-LXCH-007). The gate checks the route
   * scope {@code exchange.loadouts.notes} before the handler runs.
   *
   * @param id the loadout's id
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the notes or a problem
   */
  @GetMapping(GATEWAY + MEMBER_LOADOUTS + "/{id}" + NOTES)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> loadoutNotes(
      @NotNull @PathVariable String id,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return one(id, NOTES, LOADOUT_NOTES, request, acceptLanguage);
  }

  private @NotNull ResponseEntity<?> one(
      @NotNull String id,
      @NotNull String view,
      @NotNull String schema,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    if (!ExchangeController.UUID_SHAPE.matcher(id).matches()) {
      return responses.schemaInvalid(NO_LOADOUT_ID);
    }
    return responses.read(
        MEMBER_LOADOUTS + "/" + id.toLowerCase(Locale.ROOT) + view,
        schema,
        request,
        acceptLanguage);
  }
}
