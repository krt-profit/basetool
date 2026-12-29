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

import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.CHANGES;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.GATEWAY;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.MEMBER;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.MEMBER_BLUEPRINTS;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.MEMBER_LOADOUTS;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.MEMBER_LOANERS;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.MEMBER_REFINERY_ORDERS;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.MEMBER_SHIPS;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.MEMBER_STOCK;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.NOTES;

import de.greluc.krt.profit.basetool.ingest.config.ExchangeLimitProperties;
import de.greluc.krt.profit.basetool.ingest.config.ExchangeStoreProperties;
import de.greluc.krt.profit.basetool.ingest.contract.ExchangeSchemas;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffKind;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffStagingService;
import de.greluc.krt.profit.basetool.ingest.idempotency.ExchangeIdempotencyFilter;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeUnavailableException;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeQuotas;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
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
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The change-set routes of the member's own resources and of the org stock (REQ-XCH-045,
 * REQ-XCH-052, REQ-XCH-060): a set is checked against its v1 schema, an undeclared field is
 * reported as {@code UNKNOWN_FIELD} and left out of the relayed set, the set is counted against the
 * daily write quota and held for the member's confirmation when the backend's mass-change guard
 * asks for it.
 */
@RestController
@RequestMapping(GATEWAY)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ExchangeChangeSetController {

  /**
   * The most ops a change set may hold and still be relayed outside the large-set bulkhead
   * (REQ-XCH-023).
   */
  static final int LARGE_CHANGE_SET_OPS = 100;

  /** The code of a change set above the contract's size. */
  static final String BATCH_TOO_LARGE = "BATCH_TOO_LARGE";

  /** The change-set definition in {@code change-set.schema.json} of each of the member's feeds. */
  private static final Map<String, String> MEMBER_CHANGE_SETS =
      Map.of(
          MEMBER_BLUEPRINTS, "blueprintChangeSet",
          MEMBER_STOCK, "stockChangeSet",
          MEMBER_SHIPS, "shipChangeSet",
          MEMBER_LOANERS, "loanerChangeSet",
          MEMBER_LOADOUTS, LoadoutChangeSetLimits.DEFINITION,
          MEMBER_REFINERY_ORDERS, "refineryOrderChangeSet");

  /** Seconds a client waits when the daily write quota cannot be counted. */
  private static final long QUOTA_UNAVAILABLE_RETRY_AFTER_SECONDS = 30;

  private final ExchangeRelay relay;
  private final ExchangeSchemas schemas;
  private final ObjectMapper objectMapper;
  private final HandoffStagingService stagingService;
  private final ExchangeQuotas quotas;
  private final ExchangeLimitProperties limitProperties;
  private final ExchangeRefusals refusals;
  private final ExchangeStoreProperties storeProperties;
  private final HeldMassChanges heldMassChanges;

  /** Turns the backend's answer or a refusal into the client's. */
  private final ExchangeRelayResponses responses;

  /** Stages a held change set within the exchange's byte budget. */
  private final ExchangeHandoffStaging staging;

  /**
   * Applies a change set to one of the member's own resources — the blueprints, the stock lots, the
   * ships, the loaners (REQ-XCH-060), the loadouts (REQ-LXCH-006) or the refinery orders
   * (REQ-XCH-052); each set counts once against the daily write quota, whatever its op count.
   *
   * @param body the change set
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the change result or a problem
   */
  @PostMapping(
      value = {
        MEMBER_BLUEPRINTS + CHANGES,
        MEMBER_STOCK + CHANGES,
        MEMBER_SHIPS + CHANGES,
        MEMBER_LOANERS + CHANGES,
        MEMBER_LOADOUTS + CHANGES,
        MEMBER_REFINERY_ORDERS + CHANGES
      },
      consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> memberChanges(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    String feed = ExchangeController.matchedFeed(request);
    return changes(
        ChangeSetTarget.of(
            feed.substring(MEMBER.length()), Objects.requireNonNull(MEMBER_CHANGE_SETS.get(feed))),
        false,
        body,
        request,
        acceptLanguage);
  }

  /**
   * Books stock into and out of the pools of the member's Logistician units; every op counts
   * against the daily write quota, and the backend keeps the request's key with the result, so a
   * repeat after a lost answer books nothing again (REQ-XCH-045).
   *
   * @param body the change set
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the change result or a problem
   */
  @PostMapping(value = "/org-stock/changes", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> orgStockChanges(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return changes(ChangeSetTarget.ofOrgStock(), true, body, request, acceptLanguage);
  }

  /**
   * Sets and deletes the member's private notes on one loadout (REQ-LXCH-007); a set counts once
   * against the daily write quota.
   *
   * @param id the loadout's id
   * @param body the change set
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the change result or a problem
   */
  @PostMapping(
      value = MEMBER_LOADOUTS + "/{id}" + NOTES + CHANGES,
      consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> loadoutNoteChanges(
      @NotNull @PathVariable String id,
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    if (!ExchangeController.UUID_SHAPE.matcher(id).matches()) {
      return responses.schemaInvalid(ExchangeLoadoutController.NO_LOADOUT_ID);
    }
    return changes(
        ChangeSetTarget.ofLoadoutNotes(id.toLowerCase(Locale.ROOT)),
        false,
        body,
        request,
        acceptLanguage);
  }

  /**
   * Sanitizes and relays a change set, stages required confirmations, and validates the response.
   * Large sets use their dedicated bulkhead; rejected writes refund their counted quota.
   *
   * @param target the resource, its schema definition and its backend path
   * @param everyOpCounts whether every op counts against the daily write quota
   * @param body the change set
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the change result or a problem
   */
  private @NotNull ResponseEntity<?> changes(
      @NotNull ChangeSetTarget target,
      boolean everyOpCounts,
      @NotNull JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    ExchangeRequestContext context = ExchangeRequestContext.of(request);
    if (context == null) {
      return responses.failed();
    }
    if (body.get("ops") instanceof ArrayNode ops && ops.size() > ExchangeController.BATCH_MAX_OPS) {
      return responses.problem(
          HttpStatus.CONTENT_TOO_LARGE.value(),
          BATCH_TOO_LARGE,
          "A change set holds at most " + ExchangeController.BATCH_MAX_OPS + " ops.");
    }
    String exceeded =
        LoadoutChangeSetLimits.appliesTo(target.definition())
            ? LoadoutChangeSetLimits.exceededBy(body)
            : null;
    if (exceeded != null) {
      return responses.problem(HttpStatus.CONTENT_TOO_LARGE.value(), BATCH_TOO_LARGE, exceeded);
    }
    String schema = "change-set.schema.json#/$defs/" + target.definition();
    List<ExchangeSchemas.Violation> violations = schemas.validate(schema, body);
    if (!violations.isEmpty()) {
      return responses.schemaInvalid(violations);
    }
    ExchangeSchemas.SanitizedRequest sanitized = schemas.sanitize(schema, body);
    ResponseEntity<?> unreportable = responses.unreportable(sanitized.longPointers());
    if (unreportable != null) {
      return unreportable;
    }
    JsonNode relayed = sanitized.body();
    JsonNode stageable = target.stageable(relayed);
    if (everyOpCounts
        && !body.path("dryRun").asBoolean(false)
        && body.get("ops") instanceof ArrayNode ops
        && ops.size() > 1) {
      ResponseEntity<?> overQuota = countFurtherOps(context, request, ops.size() - 1L);
      if (overQuota != null) {
        return overQuota;
      }
    }
    String digest = heldMassChanges.digest(context, target.resource(), stageable);
    ResponseEntity<?> resent = heldMassChanges.resent(context, digest);
    if (resent != null) {
      return resent;
    }
    String path = ExchangeController.BACKEND + target.path();
    String keptKey =
        target.keyKept() ? request.getHeader(ExchangeIdempotencyFilter.IDEMPOTENCY_KEY) : null;
    ExchangeRelay.Result result =
        relayed.get("ops") instanceof ArrayNode ops && ops.size() > LARGE_CHANGE_SET_OPS
            ? relay.forwardLarge(HttpMethod.POST, path, relayed, context, acceptLanguage, keptKey)
            : relay.forward(HttpMethod.POST, path, relayed, context, acceptLanguage, keptKey);
    if (ExchangeRefusals.RELAY_BUSY.equals(result.code())) {
      quotas.refundCounted(request);
    }
    if (!result.isOk() && HeldMassChanges.MASS_CHANGE_CONFIRMATION_REQUIRED.equals(result.code())) {
      return staged(context, request, target.resource(), stageable, result, digest);
    }
    return responses.relayed(
        result, "change-result.schema.json", sanitized.warnings(), context, request);
  }

  /**
   * Counts the further ops of a change set whose every op counts against the member's daily write
   * quota (REQ-XCH-045), and refuses it with those counts given back when the quota is exceeded.
   *
   * @param context the admitted request
   * @param request the write, counted once by the limit filter
   * @param ops how many further ops to count
   * @return {@code 429 QUOTA_EXCEEDED} or {@code 503 SERVICE_UNAVAILABLE}, or {@code null} when the
   *     change set is within the quota
   */
  private @Nullable ResponseEntity<?> countFurtherOps(
      @NotNull ExchangeRequestContext context, @NotNull HttpServletRequest request, long ops) {
    long count;
    try {
      count = quotas.countFurtherOps(request, ops);
    } catch (ExchangeUnavailableException _) {
      refusals.count(ExchangeRefusals.SERVICE_UNAVAILABLE, context.clientId());
      return responses.unavailable(
          ExchangeRefusals.SERVICE_UNAVAILABLE,
          "The write quota cannot be counted; try again later.",
          QUOTA_UNAVAILABLE_RETRY_AFTER_SECONDS);
    }
    Integer override = context.client().writesPerDay();
    int limit = override == null ? limitProperties.writesPerDay() : override;
    if (count <= limit) {
      return null;
    }
    quotas.refundFurtherOps(request);
    refusals.count(ExchangeRefusals.QUOTA_EXCEEDED, context.clientId());
    return responses.quotaExceeded("The daily write quota is exhausted.");
  }

  /**
   * Stages a change set the mass-change guard held back with the time it was staged and its key,
   * records its digest so a byte-identical resend finds it, and answers where the member confirms
   * it.
   *
   * @param context the admitted request
   * @param request the write, whose quota count a budget refusal gives back
   * @param resource the resource's path segment
   * @param body the change set
   * @param result the backend's refusal
   * @param digest the change set's digest, or {@code null} when none was computed
   * @return {@code 409 MASS_CHANGE_CONFIRMATION_REQUIRED} with the {@code confirmationUrl}, or a
   *     problem when the change set cannot be staged
   */
  private @NotNull ResponseEntity<?> staged(
      @NotNull ExchangeRequestContext context,
      @NotNull HttpServletRequest request,
      @NotNull String resource,
      @NotNull JsonNode body,
      @NotNull ExchangeRelay.Result result,
      @Nullable String digest) {
    ObjectNode document = objectMapper.createObjectNode();
    document.put("clientId", context.clientId());
    document.put("installationKey", context.keyThumbprint());
    document.put("resource", resource);
    Instant stagedAt = Instant.now();
    document.put("stagedAt", stagedAt.toString());
    document.put("idempotencyKey", request.getHeader(ExchangeIdempotencyFilter.IDEMPOTENCY_KEY));
    document.set("changeSet", body);
    String json = objectMapper.writeValueAsString(document);
    long bytes = stagingService.stagedBytes(HandoffKind.MASS_CHANGE, json);
    if (json.getBytes(StandardCharsets.UTF_8).length > storeProperties.maxMassChangeBytes()
        || bytes > storeProperties.maxMassChangeBytes()) {
      return responses.problem(
          HttpStatus.CONTENT_TOO_LARGE.value(),
          BATCH_TOO_LARGE,
          "The change set is too large to hold for confirmation; send smaller batches.");
    }
    return staging.stage(
        ExchangeHandoffStaging.Subject.massChange(stagedAt),
        context,
        request,
        bytes,
        () ->
            stagingService.stageMassChange(
                context.clientId(), context.member(), json, storeProperties.maxMassChangeBytes()),
        staged ->
            heldMassChanges.staged(context, digest, staged.handoffId(), stagedAt, result.detail()));
  }
}
