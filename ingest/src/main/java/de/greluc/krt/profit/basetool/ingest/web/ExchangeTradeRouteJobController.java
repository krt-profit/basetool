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
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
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

/** Relays the start, the poll and the stop of a trade-route job (REQ-TXCH-009 to REQ-TXCH-016). */
@RestController
@RequestMapping(TRADE_ROUTES_PATH + ExchangeTradeRouteJobController.JOBS)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ExchangeTradeRouteJobController {

  static final String JOBS = "/jobs";
  static final String JOB_SCHEMA = "trade-route-job.schema.json";
  static final String REQUEST_SCHEMA = "trade-route-request.schema.json";
  static final String OPEN_SCHEMA = "trade-route-open.schema.json#/$defs/";
  static final String STEP_SCHEMA = "trade-route-step.schema.json#/$defs/";

  /** The seconds between two polls of a running job. */
  static final String POLL_SECONDS = "2";

  private static final String BACKEND_JOBS = "/trade-routes" + JOBS;
  private static final String STOP = "/stop";
  private static final Set<String> UNFINISHED = Set.of("QUEUED", "RUNNING");

  private final ExchangeRelayResponses responses;

  /**
   * Relays the start of a search.
   *
   * @param body what is searched for
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 202} with the job and its {@code Location}, or a problem
   */
  @PostMapping("/search")
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> search(
      @NotNull @RequestBody TradeRouteJobBody.Search body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return start("/search", REQUEST_SCHEMA, body.input(), request, acceptLanguage);
  }

  /**
   * Relays the opening of a saved route.
   *
   * @param body the client's request
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 202} with the job and its {@code Location}, or a problem
   */
  @PostMapping("/open-saved")
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> openSaved(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return start("/open-saved", OPEN_SCHEMA + "saved", body, request, acceptLanguage);
  }

  /**
   * Relays the opening of a shared route.
   *
   * @param body the client's request
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 202} with the job and its {@code Location}, or a problem
   */
  @PostMapping("/open-shared")
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> openShared(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return start("/open-shared", OPEN_SCHEMA + "shared", body, request, acceptLanguage);
  }

  /**
   * Relays a re-plan of the cargo.
   *
   * @param body the client's request
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 202} with the job and its {@code Location}, or a problem
   */
  @PostMapping("/replan")
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> replan(
      @NotNull @RequestBody TradeRouteJobBody.Step body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return start("/replan", STEP_SCHEMA + "replan", body.input(), request, acceptLanguage);
  }

  /**
   * Relays a search for better stops.
   *
   * @param body the client's request
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 202} with the job and its {@code Location}, or a problem
   */
  @PostMapping("/optimise")
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> optimise(
      @NotNull @RequestBody TradeRouteJobBody.Step body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return start("/optimise", STEP_SCHEMA + "optimise", body.input(), request, acceptLanguage);
  }

  /**
   * Relays the choice of a further stop.
   *
   * @param body the client's request
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 202} with the job and its {@code Location}, or a problem
   */
  @PostMapping("/candidates")
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> candidates(
      @NotNull @RequestBody TradeRouteJobBody.Step body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return start("/candidates", STEP_SCHEMA + "candidates", body.input(), request, acceptLanguage);
  }

  /**
   * Relays the choice of more cargo at a stop.
   *
   * @param body the client's request
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code 202} with the job and its {@code Location}, or a problem
   */
  @PostMapping("/alternatives")
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> alternatives(
      @NotNull @RequestBody TradeRouteJobBody.Step body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return start(
        "/alternatives", STEP_SCHEMA + "alternatives", body.input(), request, acceptLanguage);
  }

  /**
   * Relays a poll of a job.
   *
   * @param id the job's id as the path carries it
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the job, with {@code Retry-After} while it waits or runs, or a problem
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
        : paced(responses.read(BACKEND_JOBS + "/" + id, JOB_SCHEMA, request, acceptLanguage));
  }

  /**
   * Relays the stop of a job.
   *
   * @param id the job's id as the path carries it
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the job as it stands, or a problem
   */
  @PostMapping("/{id}" + STOP)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> stop(
      @NotNull @PathVariable String id,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return malformed(id)
        ? invalidId()
        : paced(
            responses.command(BACKEND_JOBS + "/" + id + STOP, JOB_SCHEMA, request, acceptLanguage));
  }

  private @NotNull ResponseEntity<?> start(
      @NotNull String kind,
      @NotNull String requestSchema,
      @NotNull TradeRouteJobBody body,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    return body.violation() == null
        ? start(kind, requestSchema, body.tree(), request, acceptLanguage)
        : responses.schemaInvalid(List.of(body.violation()));
  }

  private @NotNull ResponseEntity<?> start(
      @NotNull String kind,
      @NotNull String requestSchema,
      @NotNull JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    ResponseEntity<?> answer =
        responses.body(
            HttpMethod.POST,
            body,
            requestSchema,
            BACKEND_JOBS + kind,
            JOB_SCHEMA,
            HttpStatus.ACCEPTED,
            request,
            acceptLanguage);
    if (!(answer.getStatusCode().is2xxSuccessful() && answer.getBody() instanceof JsonNode job)) {
      return answer;
    }
    return ResponseEntity.status(answer.getStatusCode())
        .headers(answer.getHeaders())
        .header(HttpHeaders.LOCATION, TRADE_ROUTES_PATH + JOBS + "/" + job.get("id").stringValue())
        .body(job);
  }

  private static @NotNull ResponseEntity<?> paced(@NotNull ResponseEntity<?> answer) {
    if (!(answer.getStatusCode().is2xxSuccessful()
        && answer.getBody() instanceof JsonNode job
        && UNFINISHED.contains(job.get("status").stringValue()))) {
      return answer;
    }
    return ResponseEntity.status(answer.getStatusCode())
        .headers(answer.getHeaders())
        .header(HttpHeaders.RETRY_AFTER, POLL_SECONDS)
        .body(job);
  }

  private static boolean malformed(@NotNull String id) {
    return !ExchangeController.UUID_SHAPE.matcher(id).matches();
  }

  private @NotNull ResponseEntity<?> invalidId() {
    return responses.schemaInvalid(
        List.of(new ExchangeSchemas.Violation("/id", "must be a job id")));
  }
}
