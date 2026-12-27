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

import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.END;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.GATEWAY;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.MEMBER_LOADOUTS;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.OPEN_SHARE_CODE;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.SHARE;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.TAKE_OVER;

import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.idempotency.ExchangeIdempotencyFilter;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/**
 * Shares of loadouts by code (REQ-LXCH-009): a code travels in a body only, and an answer that
 * carries one is never kept for replay. The gate checks each route's scope before a handler runs.
 */
@RestController
@RequestMapping(GATEWAY)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ExchangeLoadoutShareController {

  /** The schema of the share routes' bodies and answers. */
  private static final String SCHEMA = "loadout-share.schema.json#/$defs/";

  private final ExchangeRelay relay;
  private final ExchangeRelayResponses responses;

  /**
   * Shares one of the member's loadouts; one that is shared already keeps its code.
   *
   * @param id the loadout's id
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the loadout with its share code or a problem
   */
  @PostMapping(MEMBER_LOADOUTS + "/{id}" + SHARE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> shareLoadout(
      @NotNull @PathVariable String id,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    request.setAttribute(ExchangeIdempotencyFilter.NOT_REPLAYABLE, Boolean.TRUE);
    return ofLoadout(id, SHARE, request, acceptLanguage);
  }

  /**
   * Ends the share of one of the member's loadouts; without one nothing happens.
   *
   * @param id the loadout's id
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the loadout without a share code or a problem
   */
  @PostMapping(MEMBER_LOADOUTS + "/{id}" + SHARE + END)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> endLoadoutShare(
      @NotNull @PathVariable String id,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return ofLoadout(id, SHARE + END, request, acceptLanguage);
  }

  /**
   * Opens a share code.
   *
   * @param body the code
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the kind of the share, with the content of a loadout, or a problem
   */
  @PostMapping(value = OPEN_SHARE_CODE, consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> openShareCode(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.body(
        HttpMethod.POST,
        body,
        SCHEMA + "code",
        OPEN_SHARE_CODE,
        SCHEMA + "opened",
        request,
        acceptLanguage);
  }

  /**
   * Copies a shared loadout onto one of the member's ships or loaners; the backend keeps the
   * client's key with the copy, so a repeat finds it as it is now, and no answer is kept for replay
   * here.
   *
   * @param body the code, the ship or loaner and the name
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the new loadout or a problem
   */
  @PostMapping(value = MEMBER_LOADOUTS + TAKE_OVER, consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> takeOverLoadout(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    request.setAttribute(ExchangeIdempotencyFilter.NOT_REPLAYABLE, Boolean.TRUE);
    return responses.keyedBody(
        HttpMethod.POST,
        body,
        SCHEMA + "takeOver",
        MEMBER_LOADOUTS + TAKE_OVER,
        SCHEMA + "takenOver",
        HttpStatus.OK,
        request,
        acceptLanguage);
  }

  /**
   * Relays a write on the share of one loadout, which takes no body.
   *
   * @param id the loadout's id as the path carries it
   * @param action the route below the loadout
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the loadout with its share, or a problem
   */
  private @NotNull ResponseEntity<?> ofLoadout(
      @NotNull String id,
      @NotNull String action,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    ExchangeRequestContext context = ExchangeRequestContext.of(request);
    if (context == null) {
      return responses.failed();
    }
    if (!ExchangeController.UUID_SHAPE.matcher(id).matches()) {
      return responses.schemaInvalid(ExchangeLoadoutController.NO_LOADOUT_ID);
    }
    String path = MEMBER_LOADOUTS + "/" + id.toLowerCase(Locale.ROOT) + action;
    return responses.relayed(
        relay.forward(
            HttpMethod.POST, ExchangeController.BACKEND + path, null, context, acceptLanguage),
        SCHEMA + "share",
        List.of(),
        context,
        request);
  }
}
