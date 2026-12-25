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

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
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
}
