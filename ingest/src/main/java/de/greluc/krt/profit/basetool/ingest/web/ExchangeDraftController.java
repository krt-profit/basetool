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

import de.greluc.krt.profit.basetool.ingest.config.ExchangeStoreProperties;
import de.greluc.krt.profit.basetool.ingest.config.IngestProperties;
import de.greluc.krt.profit.basetool.ingest.contract.ExchangeSchemas;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffKind;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffStagingService;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The drafts of the member's blueprints and refinery orders (REQ-XCH-019): a draft is checked
 * against its v1 schema, relayed to the backend's preview and staged as a handoff for the member's
 * review in the browser within the exchange's byte budget; nothing is written until the member
 * confirms.
 */
@RestController
@RequestMapping(GATEWAY)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ExchangeDraftController {

  /** The code of a draft too large to hand off. */
  static final String PAYLOAD_TOO_LARGE = "PAYLOAD_TOO_LARGE";

  /** The only offline-file major version the gateway reads. */
  static final String FORMAT_MAJOR = "1";

  /** The envelope field that names the offline-file format version. */
  static final String FORMAT_VERSION = "formatVersion";

  /** The violation message of an envelope of another major version. */
  static final String UNSUPPORTED_MAJOR = "unsupported major version";

  private final ExchangeRelay relay;
  private final ExchangeSchemas schemas;
  private final ObjectMapper objectMapper;
  private final HandoffStagingService stagingService;
  private final ExchangeStoreProperties storeProperties;
  private final IngestProperties ingestProperties;
  private final MeterRegistry meterRegistry;
  private final ExchangeAnswers answers;

  /** Turns the backend's answer or a refusal into the client's. */
  private final ExchangeRelayResponses responses;

  /** Stages a draft within the exchange's byte budget. */
  private final ExchangeHandoffStaging staging;

  /**
   * Stages blueprints for the member's review in the browser; nothing is written until the member
   * confirms.
   *
   * @param body the {@code basetool.blueprints} envelope
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the handoff or a problem
   */
  @PostMapping(value = "/me/drafts/blueprints", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> blueprintDraft(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return draft(
        "blueprints",
        "blueprint-draft.schema.json",
        HandoffKind.BLUEPRINT,
        ingestProperties.blueprintPath(),
        body,
        request,
        acceptLanguage);
  }

  /**
   * Stages refinery orders for the member's review in the browser; nothing is written until the
   * member confirms.
   *
   * @param body the refinery extract
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the handoff or a problem
   */
  @PostMapping(value = "/me/drafts/refinery-orders", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> refineryDraft(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return draft(
        "refinery-orders",
        "refinery-draft.schema.json",
        HandoffKind.REFINERY,
        ingestProperties.refineryPath(),
        body,
        request,
        acceptLanguage);
  }

  /**
   * Checks a draft, relays it to the backend's preview, stages the answer for the member's review
   * and answers where the member opens it, counting the relay outcome on that answer.
   *
   * @param resource the draft's path segment
   * @param schema the draft's schema
   * @param kind the handoff's kind
   * @param path the frontend page that opens the handoff
   * @param body the draft
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the draft result or a problem
   */
  private @NotNull ResponseEntity<?> draft(
      @NotNull String resource,
      @NotNull String schema,
      @NotNull HandoffKind kind,
      @NotNull String path,
      @NotNull JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    ExchangeRequestContext context = ExchangeRequestContext.of(request);
    if (context == null) {
      return responses.failed();
    }
    List<ExchangeSchemas.Violation> violations = schemas.validate(schema, body);
    if (!violations.isEmpty()) {
      return responses.schemaInvalid(violations);
    }
    ExchangeSchemas.Violation unsupported =
        kind == HandoffKind.BLUEPRINT ? unsupportedFormatMajor(body) : null;
    if (unsupported != null) {
      return responses.schemaInvalid(List.of(unsupported));
    }
    ExchangeRelay.Result result =
        relay.forward(
            HttpMethod.POST,
            ExchangeController.BACKEND + "/me/drafts/" + resource,
            body,
            context,
            acceptLanguage);
    if (!result.isOk()) {
      return responses.problem(result.status(), result.code(), result.detail());
    }
    String json = objectMapper.writeValueAsString(result.body());
    long bytes = stagingService.stagedBytes(kind, json);
    if (json.getBytes(StandardCharsets.UTF_8).length > ingestProperties.maxHandoffBytes()
        || bytes > ingestProperties.maxHandoffBytes()) {
      return responses.problem(
          HttpStatus.CONTENT_TOO_LARGE.value(),
          PAYLOAD_TOO_LARGE,
          "The draft is too large to hand off; send fewer entries.");
    }
    return staging.stage(
        ExchangeHandoffStaging.Subject.DRAFT,
        context,
        request,
        bytes,
        () ->
            stagingService.stageDraft(
                context.clientId(),
                context.member(),
                kind,
                json,
                storeProperties.maxDraftsPerClientMember()),
        staged -> handedOff(kind, path, staged, context, request));
  }

  /**
   * Counts a staged draft on {@code basetool_ingest_handoff_total} and answers where the member
   * opens it.
   *
   * @param kind the handoff's kind
   * @param path the frontend page that opens the handoff
   * @param staged the staged draft
   * @param context the admitted request
   * @param request the admitted request, whose answer is checked against its schema
   * @return the draft result, or {@code 502 BACKEND_RELAY_FAILED} when it breaks its schema
   */
  private @NotNull ResponseEntity<?> handedOff(
      @NotNull HandoffKind kind,
      @NotNull String path,
      @NotNull HandoffStagingService.Staged staged,
      @NotNull ExchangeRequestContext context,
      @NotNull HttpServletRequest request) {
    meterRegistry
        .counter(MetricNames.INGEST_HANDOFF, MetricNames.TAG_KIND, kind.name())
        .increment();
    ObjectNode answer = objectMapper.createObjectNode();
    answer.put(
        "frontendUrl",
        ingestProperties.frontendBaseUrl() + path + "?handoff=" + staged.handoffId());
    answer.put("handoffId", staged.handoffId());
    answer.put("kind", kind.name());
    boolean passes = answers.passesRelayed(answer, "draft-result.schema.json", request, context);
    return passes ? responses.ok(answer) : responses.failed();
  }

  /**
   * Refuses an envelope whose {@code formatVersion} names a major other than {@value
   * #FORMAT_MAJOR}; every {@code 1.x} passes (REQ-XCH-019).
   *
   * @param envelope an envelope that already matches its schema
   * @return the violation at {@code /formatVersion}, or {@code null} when the major is supported
   */
  static @Nullable ExchangeSchemas.Violation unsupportedFormatMajor(@NotNull JsonNode envelope) {
    JsonNode version = envelope.get(FORMAT_VERSION);
    if (version == null || !version.isString()) {
      return null;
    }
    String value = version.stringValue();
    int dot = value.indexOf('.');
    String major = dot < 0 ? value : value.substring(0, dot);
    return FORMAT_MAJOR.equals(major)
        ? null
        : new ExchangeSchemas.Violation("/" + FORMAT_VERSION, UNSUPPORTED_MAJOR);
  }
}
