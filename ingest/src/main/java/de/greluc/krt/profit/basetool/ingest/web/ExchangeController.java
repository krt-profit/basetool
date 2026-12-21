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
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.MEMBER_BLUEPRINTS;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.MEMBER_REFINERY_ORDERS;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.MEMBER_SHIPS;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.MEMBER_STOCK;

import de.greluc.krt.profit.basetool.ingest.config.ExchangeGatewayProperties;
import de.greluc.krt.profit.basetool.ingest.contract.ExchangeSchemas;
import de.greluc.krt.profit.basetool.ingest.gate.CatalogScopeTransition;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.HandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The service document, the member's and the org stock's reads and the single-body writes of the
 * exchange (REQ-XCH-001), each behind both exchange gates: a body is checked against its v1 schema
 * before the relay, an undeclared field is reported as {@code UNKNOWN_FIELD}, and the answer
 * reaches the client only when it matches its schema and declares every property (REQ-XCH-050).
 */
@RestController
@RequestMapping(GATEWAY)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ExchangeController {

  /** The API version the service document reports. */
  static final String API_VERSION = "1.0";

  /** The largest change set, as the contract fixes it. */
  static final int BATCH_MAX_OPS = 500;

  /** The largest page, as the contract fixes it. */
  static final int PAGE_MAX_LIMIT = 1000;

  /** The code of a cursor the server can no longer serve. */
  static final String CURSOR_EXPIRED = "CURSOR_EXPIRED";

  /** The relay prefix of the backend's exchange surface. */
  static final String BACKEND = "/api/v1/exchange";

  /** The route of the Lager's locations, the same below the backend's relay prefix. */
  private static final String LOCATIONS = "/catalog/locations";

  /** The deprecated feature the service document names while the scope transition runs. */
  static final String SCOPE_TRANSITION_FEATURE =
      "catalog/resolve and catalog/locations without the catalogue domain's read scope";

  /** The documentation page of the scope transition, relative to the documentation root. */
  private static final String SCOPE_TRANSITION_DOCS = "resources/catalog#scopes";

  /** The route of the member's units' open demand, the same below the backend's relay prefix. */
  private static final String ORG_DEMAND = "/me/org-demand";

  /** The route of the member's direct org units, the same below the backend's relay prefix. */
  private static final String ORG_UNITS = "/me/org-units";

  /** The page schema of each of the member's feeds. */
  private static final Map<String, String> MEMBER_FEED_PAGES =
      Map.of(
          MEMBER_BLUEPRINTS, "page.schema.json#/$defs/blueprintPage",
          MEMBER_STOCK, "page.schema.json#/$defs/stockPage",
          MEMBER_SHIPS, "page.schema.json#/$defs/shipPage",
          MEMBER_REFINERY_ORDERS, "page.schema.json#/$defs/refineryOrderPage");

  /** The shape of an id the gateway relays in a path or query. */
  static final Pattern UUID_SHAPE =
      Pattern.compile(
          "^[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}$");

  private final ExchangeRelay relay;
  private final ExchangeGatewayProperties properties;
  private final ObjectMapper objectMapper;
  private final ExchangeAnswers answers;

  /** Relays a read and turns the backend's answer or a refusal into the client's. */
  private final ExchangeRelayResponses responses;

  /** Counts a resolve of items against the daily catalogue transfer cap. */
  private final ExchangeResolveTransfers resolveTransfers;

  /** Holds resolve and locations to their catalogue domain's read scope (REQ-CATX-028). */
  private final ExchangeCatalogScopes catalogScopes;

  /** Tells whether the catalogue scope transition still runs and when it ends. */
  private final CatalogScopeTransition scopeTransition;

  /**
   * Returns the service document: what this token may do and what the server expects.
   *
   * <p>The document names {@code installationId} from the backend's installation lookup; when the
   * backend refuses that lookup with a code a client may see, such as {@code TERMS_NOT_ACCEPTED} or
   * {@code CLIENT_SUSPENDED}, the refusal is answered instead of a document (REQ-XCH-007). While
   * the catalogue scope transition runs, {@code deprecations} names it with its end (REQ-CATX-028).
   *
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the document, without {@code installationId} when the lookup failed, or the backend's
   *     refusal of the lookup
   */
  @GetMapping
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> serviceDocument(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    ExchangeRequestContext context = ExchangeRequestContext.of(request);
    if (context == null) {
      return responses.failed();
    }
    ObjectNode document = objectMapper.createObjectNode();
    document.put("apiVersion", API_VERSION);
    ArrayNode capabilities = document.putArray("capabilities");
    new TreeSet<>(context.capabilities()).forEach(capabilities::add);
    ExchangeRelay.Result installation =
        relay.forward(HttpMethod.GET, BACKEND + "/me/installation", null, context, acceptLanguage);
    if (ExchangeRelay.passesThrough(installation.code())) {
      return responses.problem(installation.status(), installation.code(), installation.detail());
    }
    if (installation.isOk() && installation.body().get("installationId") != null) {
      document.set("installationId", installation.body().get("installationId"));
    }
    ObjectNode limits = document.putObject("limits");
    limits.put("batchMaxOps", BATCH_MAX_OPS);
    putOverride(limits, "requestsPerMinute", context.client().requestsPerMinute());
    putOverride(limits, "writesPerDay", context.client().writesPerDay());
    putOverride(
        limits,
        "catalogMemberRequestsPerMinute",
        context.client().catalogMemberRequestsPerMinute());
    putOverride(
        limits,
        "catalogClientRequestsPerMinute",
        context.client().catalogClientRequestsPerMinute());
    putOverride(limits, "catalogTransfersPerDay", context.client().catalogTransfersPerDay());
    ArrayNode deprecations = document.putArray("deprecations");
    if (scopeTransition.open()) {
      deprecations
          .addObject()
          .put("feature", SCOPE_TRANSITION_FEATURE)
          .put("sunset", scopeTransition.end().toString())
          .put("link", docsLink(SCOPE_TRANSITION_DOCS));
    }
    document.put("docsUrl", properties.docsUrl());
    document.put("minClientVersion", context.client().minClientVersion());
    String schema = "service-document.schema.json";
    boolean passes =
        installation.isOk()
            ? answers.passesRelayed(document, schema, request, context)
            : answers.passes(document, schema, request);
    return passes ? responses.ok(document) : responses.failed();
  }

  /**
   * Names a registry override in the service document's limits; a limit the registry does not set
   * is left out.
   *
   * @param limits the document's limits
   * @param name the limit's member name
   * @param override the registry client's value, or {@code null}
   */
  private static void putOverride(
      @NotNull ObjectNode limits, @NotNull String name, @Nullable Integer override) {
    if (override != null) {
      limits.put(name, override);
    }
  }

  /**
   * Returns the absolute link of a documentation page.
   *
   * @param page the page below the documentation root, such as {@code resources/catalog}
   * @return the page below {@link ExchangeGatewayProperties#docsUrl()}
   */
  private @NotNull String docsLink(@NotNull String page) {
    String root = properties.docsUrl();
    return (root.endsWith("/") ? root : root + "/") + page;
  }

  /**
   * Labels the calling installation.
   *
   * @param body the label
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the labelled installation
   */
  @PostMapping(value = "/me/installation", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> installation(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.body(
        HttpMethod.POST,
        body,
        "installation.schema.json",
        "/me/installation",
        "installation.schema.json",
        request,
        acceptLanguage);
  }

  /**
   * Answers whether an RSI handle belongs to the member, never disclosing the stored one.
   *
   * @param body the handle
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return {@code match}, {@code mismatch} or {@code unknown}
   */
  @PostMapping(value = "/me/account-check", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> accountCheck(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.body(
        HttpMethod.POST,
        body,
        "account-check-request.schema.json",
        "/me/account-check",
        "account-check-response.schema.json",
        request,
        acceptLanguage);
  }

  /**
   * Resolves item references under the read scope of the catalogue domain the {@code kind} resolves
   * (REQ-CATX-028); a resolve of items counts against the daily catalogue transfer cap
   * (REQ-CATX-014).
   *
   * @param body the references
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return one result per reference, or the scope's or the cap's refusal
   */
  @PostMapping(value = "/catalog/resolve", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> resolve(
      @NotNull @RequestBody JsonNode body,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    ResponseEntity<?> refused = catalogScopes.admitResolve(body, request);
    if (refused == null) {
      refused = resolveTransfers.admit(body, request);
    }
    if (refused != null) {
      return refused;
    }
    return responses.body(
        HttpMethod.POST,
        body,
        "resolve-request.schema.json",
        "/catalog/resolve",
        "resolve-response.schema.json",
        request,
        acceptLanguage);
  }

  /**
   * Lists the Lager's non-hidden locations under the starmap's read scope (REQ-CATX-028).
   *
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the locations, or the scope's refusal
   */
  @GetMapping(LOCATIONS)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> locations(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    ResponseEntity<?> refused = catalogScopes.admitLocations(request);
    if (refused != null) {
      return refused;
    }
    return responses.read(LOCATIONS, "location-list.schema.json", request, acceptLanguage);
  }

  /**
   * Returns a snapshot page of one of the member's own feeds — the blueprints, the personal stock
   * lots, the ships or the open and running refinery orders (REQ-XCH-051) — or with {@code cursor}
   * the changes since it.
   *
   * @param cursor the cursor of the last page, or {@code null} for a new snapshot
   * @param limit the page size, 1 to 1000, or {@code null} for the default
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @GetMapping({MEMBER_BLUEPRINTS, MEMBER_STOCK, MEMBER_SHIPS, MEMBER_REFINERY_ORDERS})
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> memberFeed(
      @Nullable @RequestParam(required = false) String cursor,
      @Nullable @RequestParam(required = false) String limit,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    String feed = matchedFeed(request);
    return responses.page(
        feed,
        Objects.requireNonNull(MEMBER_FEED_PAGES.get(feed)),
        cursor,
        limit,
        request,
        acceptLanguage);
  }

  /**
   * Returns the anonymised open demand of the units the member belongs to.
   *
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the demand or a problem
   */
  @GetMapping(ORG_DEMAND)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> orgDemand(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.read(ORG_DEMAND, "org-demand.schema.json", request, acceptLanguage);
  }

  /**
   * Returns the org units the member directly belongs to.
   *
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the org units or a problem
   */
  @GetMapping(ORG_UNITS)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> orgUnits(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.read(ORG_UNITS, "org-unit-list.schema.json", request, acceptLanguage);
  }

  /**
   * Returns a snapshot page of the shared stock of the member's direct units.
   *
   * @param cursor the cursor of the last page, or {@code null} for a new snapshot
   * @param limit the page size, 1 to 1000, or {@code null} for the default
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @GetMapping("/org-stock")
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> orgStock(
      @Nullable @RequestParam(required = false) String cursor,
      @Nullable @RequestParam(required = false) String limit,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.page(
        "/org-stock",
        "page.schema.json#/$defs/orgStockPage",
        cursor,
        limit,
        request,
        acceptLanguage);
  }

  /**
   * Lists the members a book-in into one of the member's Logistician units may name as holder.
   *
   * @param unit the unit's id
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the roster or a problem
   */
  @GetMapping("/org-stock/members")
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> orgStockMembers(
      @Nullable @RequestParam(required = false) String unit,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    ExchangeRequestContext context = ExchangeRequestContext.of(request);
    if (context == null) {
      return responses.failed();
    }
    if (unit == null || !UUID_SHAPE.matcher(unit).matches()) {
      return responses.schemaInvalid(
          List.of(new ExchangeSchemas.Violation("/unit", "must be a unit id")));
    }
    return responses.relayed(
        relay.forward(
            HttpMethod.GET,
            BACKEND + "/org-stock/members?unit=" + unit.toLowerCase(Locale.ROOT),
            null,
            context,
            acceptLanguage),
        "org-stock-members.schema.json",
        List.of(),
        context,
        request);
  }

  /**
   * Lists the job orders and missions an entry of one of the member's Logistician units may be
   * earmarked to, for one material or item.
   *
   * @param unit the unit's id
   * @param material the material's or item's id, as the org stock's lots name it
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the targets or a problem
   */
  @GetMapping("/org-stock/targets")
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> orgStockTargets(
      @Nullable @RequestParam(required = false) String unit,
      @Nullable @RequestParam(required = false) String material,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    ExchangeRequestContext context = ExchangeRequestContext.of(request);
    if (context == null) {
      return responses.failed();
    }
    List<ExchangeSchemas.Violation> violations = new ArrayList<>();
    if (unit == null || !UUID_SHAPE.matcher(unit).matches()) {
      violations.add(new ExchangeSchemas.Violation("/unit", "must be a unit id"));
    }
    if (material == null || !UUID_SHAPE.matcher(material).matches()) {
      violations.add(new ExchangeSchemas.Violation("/material", "must be a material or item id"));
    }
    if (!violations.isEmpty()) {
      return responses.schemaInvalid(violations);
    }
    return responses.relayed(
        relay.forward(
            HttpMethod.GET,
            BACKEND
                + "/org-stock/targets?unit="
                + Objects.requireNonNull(unit).toLowerCase(Locale.ROOT)
                + "&material="
                + Objects.requireNonNull(material).toLowerCase(Locale.ROOT),
            null,
            context,
            acceptLanguage),
        "org-stock-targets.schema.json",
        List.of(),
        context,
        request);
  }

  /**
   * Reads the member feed a request of a feed or of its change set matched.
   *
   * @param request a request a member-feed route matched
   * @return the feed below {@code /exchange/v1}, such as {@code /me/stock}
   */
  static @NotNull String matchedFeed(@NotNull HttpServletRequest request) {
    String path =
        String.valueOf(
                Objects.requireNonNull(
                    request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE)))
            .substring(GATEWAY.length());
    return path.endsWith(CHANGES) ? path.substring(0, path.length() - CHANGES.length()) : path;
  }
}
