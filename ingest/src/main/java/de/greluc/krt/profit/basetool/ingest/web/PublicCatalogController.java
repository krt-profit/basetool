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

import de.greluc.krt.profit.basetool.ingest.contract.PublicCatalogRoutes;
import de.greluc.krt.profit.basetool.ingest.edge.PublicCatalogSwitchFilter;
import de.greluc.krt.profit.basetool.ingest.limits.PublicCatalogTransferCap;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.observability.PublicCatalogOutcome;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import de.greluc.krt.profit.basetool.ingest.relay.PublicCatalogRelay;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/**
 * The anonymous public catalogue (REQ-CATX-016): each domain's public entry point and pages,
 * relayed in the gateway's own name and checked against the public schemas, so a member-variant
 * answer never leaves the gateway. Every answer carries its own {@code Cache-Control}: the entry
 * point briefly, a page for a week as immutable, an expired version for an hour, anything else
 * {@code no-store}. {@link PublicCatalogSwitchFilter} admits a request first; an entry point
 * answered {@code 200} counts against the network's daily cap (REQ-CATX-017).
 */
@RestController
@RequiredArgsConstructor
@PreAuthorize("permitAll()")
public class PublicCatalogController {

  /** The {@code Cache-Control} of a public entry point and of its {@code 304}. */
  static final String ENTRY_CACHE_CONTROL = "public, max-age=300";

  /** The {@code Cache-Control} of a public page, which never changes within its version. */
  static final String PAGE_CACHE_CONTROL = "public, max-age=604800, immutable";

  /** The {@code Cache-Control} of {@code 410 CATALOG_VERSION_EXPIRED}. */
  static final String GONE_CACHE_CONTROL = "public, max-age=3600";

  /** The schema of every domain's public entry point. */
  private static final String ENTRY_SCHEMA = "catalog-entry.schema.json#/$defs/public";

  /** The detail of a transfer over the network's daily cap. */
  static final String QUOTA_DETAIL =
      "This network fetched this domain's entry point as often as it may today; retry after"
          + " Retry-After.";

  /** The detail of a transfer the daily cap cannot count. */
  static final String UNAVAILABLE_DETAIL =
      "The public catalogue cannot count transfers right now; retry after Retry-After.";

  private final PublicCatalogRelay relay;
  private final PublicCatalogTransferCap cap;
  private final ExchangeAnswers answers;
  private final ExchangeRelayResponses responses;

  /**
   * Reads the manufacturers domain's public entry point.
   *
   * @param request the request
   * @param ifNoneMatch the entity tags the caller holds, or {@code null}
   * @return the entry point, {@code 304} when the caller holds its version, or a problem
   */
  @GetMapping(PublicCatalogRoutes.MANUFACTURERS)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> manufacturers(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch) {
    return entry(CatalogDomain.MANUFACTURERS, request, ifNoneMatch);
  }

  /**
   * Reads one page of a public manufacturers snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the request
   * @return the page or a problem
   */
  @GetMapping(PublicCatalogRoutes.MANUFACTURERS + PublicCatalogRoutes.PAGE)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> manufacturersPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request) {
    return page(CatalogDomain.MANUFACTURERS, version, page, request);
  }

  /**
   * Reads the items domain's public entry point.
   *
   * @param request the request
   * @param ifNoneMatch the entity tags the caller holds, or {@code null}
   * @return the entry point, {@code 304} when the caller holds its version, or a problem
   */
  @GetMapping(PublicCatalogRoutes.ITEMS)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> items(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch) {
    return entry(CatalogDomain.ITEMS, request, ifNoneMatch);
  }

  /**
   * Reads one page of a public items snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the request
   * @return the page or a problem
   */
  @GetMapping(PublicCatalogRoutes.ITEMS + PublicCatalogRoutes.PAGE)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> itemsPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request) {
    return page(CatalogDomain.ITEMS, version, page, request);
  }

  /**
   * Reads the blueprints domain's public entry point.
   *
   * @param request the request
   * @param ifNoneMatch the entity tags the caller holds, or {@code null}
   * @return the entry point, {@code 304} when the caller holds its version, or a problem
   */
  @GetMapping(PublicCatalogRoutes.BLUEPRINTS)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> blueprints(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch) {
    return entry(CatalogDomain.BLUEPRINTS, request, ifNoneMatch);
  }

  /**
   * Reads one page of a public blueprints snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the request
   * @return the page or a problem
   */
  @GetMapping(PublicCatalogRoutes.BLUEPRINTS + PublicCatalogRoutes.PAGE)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> blueprintsPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request) {
    return page(CatalogDomain.BLUEPRINTS, version, page, request);
  }

  /**
   * Reads the commodities domain's public entry point.
   *
   * @param request the request
   * @param ifNoneMatch the entity tags the caller holds, or {@code null}
   * @return the entry point, {@code 304} when the caller holds its version, or a problem
   */
  @GetMapping(PublicCatalogRoutes.COMMODITIES)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> commodities(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch) {
    return entry(CatalogDomain.COMMODITIES, request, ifNoneMatch);
  }

  /**
   * Reads one page of a public commodities snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the request
   * @return the page or a problem
   */
  @GetMapping(PublicCatalogRoutes.COMMODITIES + PublicCatalogRoutes.PAGE)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> commoditiesPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request) {
    return page(CatalogDomain.COMMODITIES, version, page, request);
  }

  /**
   * Reads the blueprint pools domain's public entry point.
   *
   * @param request the request
   * @param ifNoneMatch the entity tags the caller holds, or {@code null}
   * @return the entry point, {@code 304} when the caller holds its version, or a problem
   */
  @GetMapping(PublicCatalogRoutes.BLUEPRINT_POOLS)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> blueprintPools(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch) {
    return entry(CatalogDomain.BLUEPRINT_POOLS, request, ifNoneMatch);
  }

  /**
   * Reads one page of a public blueprint pools snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the request
   * @return the page or a problem
   */
  @GetMapping(PublicCatalogRoutes.BLUEPRINT_POOLS + PublicCatalogRoutes.PAGE)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> blueprintPoolsPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request) {
    return page(CatalogDomain.BLUEPRINT_POOLS, version, page, request);
  }

  /**
   * Reads the contracts domain's public entry point.
   *
   * @param request the request
   * @param ifNoneMatch the entity tags the caller holds, or {@code null}
   * @return the entry point, {@code 304} when the caller holds its version, or a problem
   */
  @GetMapping(PublicCatalogRoutes.CONTRACTS)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> contracts(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch) {
    return entry(CatalogDomain.CONTRACTS, request, ifNoneMatch);
  }

  /**
   * Reads one page of a public contracts snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the request
   * @return the page or a problem
   */
  @GetMapping(PublicCatalogRoutes.CONTRACTS + PublicCatalogRoutes.PAGE)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> contractsPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request) {
    return page(CatalogDomain.CONTRACTS, version, page, request);
  }

  /**
   * Reads the contract scenarios domain's public entry point.
   *
   * @param request the request
   * @param ifNoneMatch the entity tags the caller holds, or {@code null}
   * @return the entry point, {@code 304} when the caller holds its version, or a problem
   */
  @GetMapping(PublicCatalogRoutes.CONTRACT_SCENARIOS)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> contractScenarios(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch) {
    return entry(CatalogDomain.CONTRACT_SCENARIOS, request, ifNoneMatch);
  }

  /**
   * Reads one page of a public contract scenarios snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the request
   * @return the page or a problem
   */
  @GetMapping(PublicCatalogRoutes.CONTRACT_SCENARIOS + PublicCatalogRoutes.PAGE)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> contractScenariosPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request) {
    return page(CatalogDomain.CONTRACT_SCENARIOS, version, page, request);
  }

  /**
   * Reads the factions domain's public entry point.
   *
   * @param request the request
   * @param ifNoneMatch the entity tags the caller holds, or {@code null}
   * @return the entry point, {@code 304} when the caller holds its version, or a problem
   */
  @GetMapping(PublicCatalogRoutes.FACTIONS)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> factions(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch) {
    return entry(CatalogDomain.FACTIONS, request, ifNoneMatch);
  }

  /**
   * Reads one page of a public factions snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the request
   * @return the page or a problem
   */
  @GetMapping(PublicCatalogRoutes.FACTIONS + PublicCatalogRoutes.PAGE)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> factionsPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request) {
    return page(CatalogDomain.FACTIONS, version, page, request);
  }

  /**
   * Reads the ships domain's public entry point.
   *
   * @param request the request
   * @param ifNoneMatch the entity tags the caller holds, or {@code null}
   * @return the entry point, {@code 304} when the caller holds its version, or a problem
   */
  @GetMapping(PublicCatalogRoutes.SHIPS)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> ships(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch) {
    return entry(CatalogDomain.SHIPS, request, ifNoneMatch);
  }

  /**
   * Reads one page of a public ships snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the request
   * @return the page or a problem
   */
  @GetMapping(PublicCatalogRoutes.SHIPS + PublicCatalogRoutes.PAGE)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> shipsPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request) {
    return page(CatalogDomain.SHIPS, version, page, request);
  }

  /**
   * Reads the loadouts domain's public entry point.
   *
   * @param request the request
   * @param ifNoneMatch the entity tags the caller holds, or {@code null}
   * @return the entry point, {@code 304} when the caller holds its version, or a problem
   */
  @GetMapping(PublicCatalogRoutes.LOADOUTS)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> loadouts(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch) {
    return entry(CatalogDomain.LOADOUTS, request, ifNoneMatch);
  }

  /**
   * Reads one page of a public loadouts snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the request
   * @return the page or a problem
   */
  @GetMapping(PublicCatalogRoutes.LOADOUTS + PublicCatalogRoutes.PAGE)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> loadoutsPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request) {
    return page(CatalogDomain.LOADOUTS, version, page, request);
  }

  /**
   * Reads the starmap domain's public entry point.
   *
   * @param request the request
   * @param ifNoneMatch the entity tags the caller holds, or {@code null}
   * @return the entry point, {@code 304} when the caller holds its version, or a problem
   */
  @GetMapping(PublicCatalogRoutes.STARMAP)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> starmap(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch) {
    return entry(CatalogDomain.STARMAP, request, ifNoneMatch);
  }

  /**
   * Reads one page of a public starmap snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the request
   * @return the page or a problem
   */
  @GetMapping(PublicCatalogRoutes.STARMAP + PublicCatalogRoutes.PAGE)
  @PreAuthorize("permitAll()")
  public @NotNull ResponseEntity<?> starmapPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request) {
    return page(CatalogDomain.STARMAP, version, page, request);
  }

  /**
   * Relays a domain's public entry point, checks it and tags it with its version.
   *
   * @param domain the domain
   * @param request the request
   * @param ifNoneMatch the entity tags the caller holds, or {@code null}
   * @return the entry point, {@code 304} when an entity tag matches its version, or a problem
   */
  private @NotNull ResponseEntity<?> entry(
      @NotNull CatalogDomain domain,
      @NotNull HttpServletRequest request,
      @Nullable String ifNoneMatch) {
    ResponseEntity<?> answer = read(domain.getSlug(), ENTRY_SCHEMA, request);
    if (!(answer.getBody() instanceof JsonNode body)) {
      return answer;
    }
    ResponseEntity<?> tagged = CatalogSnapshots.entry(body, ifNoneMatch, ENTRY_CACHE_CONTROL);
    return tagged.getStatusCode().isSameCodeAs(HttpStatus.OK)
        ? capped(tagged, domain, request)
        : tagged;
  }

  /**
   * Lets a would-be transfer out only within the network's daily cap: over it {@code 429
   * QUOTA_EXCEEDED} until the next UTC day, without a counter {@code 503 SERVICE_UNAVAILABLE}.
   *
   * @param transfer the entry point answered {@code 200}
   * @param domain the domain
   * @param request the request whose remote address the cap counts
   * @return the transfer, or the refusal, which is never cached
   */
  private @NotNull ResponseEntity<?> capped(
      @NotNull ResponseEntity<?> transfer,
      @NotNull CatalogDomain domain,
      @NotNull HttpServletRequest request) {
    PublicCatalogTransferCap.Admission admission =
        cap.admit(request.getRemoteAddr(), domain.getSlug());
    return switch (admission.verdict()) {
      case ADMITTED -> transfer;
      case EXHAUSTED -> {
        PublicCatalogOutcome.QUOTA_EXCEEDED.mark(request);
        yield withCacheControl(
            responses.refused(
                HttpStatus.TOO_MANY_REQUESTS,
                ExchangeRefusals.QUOTA_EXCEEDED,
                QUOTA_DETAIL,
                admission.retryAfterSeconds()),
            PublicCatalogSwitchFilter.NO_STORE);
      }
      case UNAVAILABLE -> {
        PublicCatalogOutcome.UNAVAILABLE.mark(request);
        yield withCacheControl(
            responses.unavailable(
                ExchangeRefusals.SERVICE_UNAVAILABLE,
                UNAVAILABLE_DETAIL,
                admission.retryAfterSeconds()),
            PublicCatalogSwitchFilter.NO_STORE);
      }
    };
  }

  /**
   * Checks a page request's version and page, relays it and checks the page.
   *
   * @param domain the domain
   * @param version the raw snapshot version
   * @param page the raw page number
   * @param request the request
   * @return the page, {@code 404 NOT_FOUND} for a malformed version or page, or a problem
   */
  private @NotNull ResponseEntity<?> page(
      @NotNull CatalogDomain domain,
      @NotNull String version,
      @NotNull String page,
      @NotNull HttpServletRequest request) {
    if (!CatalogSnapshots.wellFormed(version, page)) {
      return problem(
          HttpStatus.NOT_FOUND.value(),
          ExchangeRefusals.NOT_FOUND,
          CatalogSnapshots.NOT_FOUND_DETAIL);
    }
    ResponseEntity<?> answer =
        read(
            CatalogSnapshots.pagePath(domain, version, page),
            Objects.requireNonNull(domain.getPublicPageSchema(), domain.getSlug()),
            request);
    return answer.getBody() instanceof JsonNode body
        ? CatalogSnapshots.page(body, PAGE_CACHE_CONTROL)
        : answer;
  }

  /**
   * Relays a read and lets the answer through only when it holds its public schema.
   *
   * @param path the path below the backend's public catalogue domains
   * @param schema the answer's public schema
   * @param request the request, named in the log of a broken answer
   * @return {@code 200} with the checked document, or a problem with its {@code Cache-Control}
   */
  private @NotNull ResponseEntity<?> read(
      @NotNull String path, @NotNull String schema, @NotNull HttpServletRequest request) {
    ExchangeRelay.Result result = relay.forward(path);
    if (!result.isOk()) {
      if (ExchangeRefusals.EXCHANGE_DISABLED.equals(result.code())) {
        PublicCatalogOutcome.DISABLED.mark(request);
      }
      return problem(result.status(), result.code(), result.detail());
    }
    JsonNode body = result.body();
    if (!answers.passes(body, schema, request)) {
      PublicCatalogOutcome.CONTRACT_BROKEN.mark(request);
      relay.countContractBroken();
      ExchangeRelay.Result failed = ExchangeRelay.Result.failed();
      return problem(failed.status(), failed.code(), failed.detail());
    }
    relay.countPassedOn();
    return ResponseEntity.ok().body(body);
  }

  /**
   * Builds a problem answer with the {@code Cache-Control} its status allows: an expired version
   * may be cached for an hour, every other problem not at all.
   *
   * @param status the status
   * @param code the code
   * @param detail the detail
   * @return the answer
   */
  private @NotNull ResponseEntity<?> problem(
      int status, @Nullable String code, @Nullable String detail) {
    String cacheControl =
        status == HttpStatus.GONE.value() ? GONE_CACHE_CONTROL : PublicCatalogSwitchFilter.NO_STORE;
    return withCacheControl(responses.problem(status, code, detail), cacheControl);
  }

  /**
   * Copies an answer with the given {@code Cache-Control}.
   *
   * @param answer the answer
   * @param cacheControl the {@code Cache-Control}
   * @return the answer with its headers and that {@code Cache-Control}
   */
  private static @NotNull ResponseEntity<?> withCacheControl(
      @NotNull ResponseEntity<?> answer, @NotNull String cacheControl) {
    return ResponseEntity.status(answer.getStatusCode())
        .headers(headers -> {
          headers.addAll(answer.getHeaders());
          headers.setCacheControl(cacheControl);
        })
        .body(answer.getBody());
  }
}
