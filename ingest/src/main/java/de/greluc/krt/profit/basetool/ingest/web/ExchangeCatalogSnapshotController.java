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
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.ETag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/**
 * The catalogue snapshots on the gateway (REQ-CATX-004, REQ-CATX-005): a domain's entry point and
 * its immutable pages, relayed to the backend and checked against their schemas. The gateway sets
 * the caching headers itself, since the relay passes no backend header on: the entry carries its
 * version as a strong {@code ETag} and answers a matching {@code If-None-Match} with {@code 304}.
 * The route's scope is checked by the gate before a handler runs.
 */
@RestController
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ExchangeCatalogSnapshotController {

  /** The {@code Cache-Control} of an entry point and of its {@code 304}. */
  static final String ENTRY_CACHE_CONTROL = "private, max-age=300";

  /** The {@code Cache-Control} of a page, which never changes within its version. */
  static final String PAGE_CACHE_CONTROL = "private, max-age=604800, immutable";

  /** A page number: a positive integer of at most 6 digits. */
  private static final Pattern PAGE = Pattern.compile("^[1-9][0-9]{0,5}$");

  /** The schema of every domain's entry point. */
  private static final String ENTRY_SCHEMA = "catalog-entry.schema.json";

  /** The entry point's member that names the version, and so the {@code ETag}. */
  private static final String VERSION_FIELD = "version";

  /** The backend's catalogue domains below its relay prefix. */
  private static final String BACKEND_DOMAINS = "/catalog/domains/";

  /** The backend's page path between a domain and its version. */
  private static final String BACKEND_VERSION = "/v/";

  /** The detail of a page request whose version or page is malformed. */
  private static final String NOT_FOUND_DETAIL = "No such catalogue version or page.";

  private final ExchangeRelayResponses responses;

  /**
   * Reads the manufacturers domain's entry point.
   *
   * @param request the admitted request
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param acceptLanguage the caller's language
   * @return the entry point, {@code 304} when the client holds its version, or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_MANUFACTURERS)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> manufacturers(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return entry(CatalogDomain.MANUFACTURERS, request, ifNoneMatch, acceptLanguage);
  }

  /**
   * Reads one page of a manufacturers snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @GetMapping(
      ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_MANUFACTURERS + ExchangeRoutes.CATALOG_PAGE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> manufacturersPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return page(CatalogDomain.MANUFACTURERS, version, page, request, acceptLanguage);
  }

  /**
   * Reads the items domain's entry point.
   *
   * @param request the admitted request
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param acceptLanguage the caller's language
   * @return the entry point, {@code 304} when the client holds its version, or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_ITEMS)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> items(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return entry(CatalogDomain.ITEMS, request, ifNoneMatch, acceptLanguage);
  }

  /**
   * Reads one page of an items snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_ITEMS + ExchangeRoutes.CATALOG_PAGE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> itemsPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return page(CatalogDomain.ITEMS, version, page, request, acceptLanguage);
  }

  /**
   * Reads the blueprints domain's entry point.
   *
   * @param request the admitted request
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param acceptLanguage the caller's language
   * @return the entry point, {@code 304} when the client holds its version, or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_BLUEPRINTS)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> blueprints(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return entry(CatalogDomain.BLUEPRINTS, request, ifNoneMatch, acceptLanguage);
  }

  /**
   * Reads one page of a blueprints snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @GetMapping(
      ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_BLUEPRINTS + ExchangeRoutes.CATALOG_PAGE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> blueprintsPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return page(CatalogDomain.BLUEPRINTS, version, page, request, acceptLanguage);
  }

  /**
   * Reads the commodities domain's entry point.
   *
   * @param request the admitted request
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param acceptLanguage the caller's language
   * @return the entry point, {@code 304} when the client holds its version, or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_COMMODITIES)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> commodities(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return entry(CatalogDomain.COMMODITIES, request, ifNoneMatch, acceptLanguage);
  }

  /**
   * Reads one page of a commodities snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @GetMapping(
      ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_COMMODITIES + ExchangeRoutes.CATALOG_PAGE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> commoditiesPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return page(CatalogDomain.COMMODITIES, version, page, request, acceptLanguage);
  }

  /**
   * Reads the blueprint pools domain's entry point.
   *
   * @param request the admitted request
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param acceptLanguage the caller's language
   * @return the entry point, {@code 304} when the client holds its version, or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_BLUEPRINT_POOLS)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> blueprintPools(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return entry(CatalogDomain.BLUEPRINT_POOLS, request, ifNoneMatch, acceptLanguage);
  }

  /**
   * Reads one page of a blueprint pools snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @GetMapping(
      ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_BLUEPRINT_POOLS + ExchangeRoutes.CATALOG_PAGE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> blueprintPoolsPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return page(CatalogDomain.BLUEPRINT_POOLS, version, page, request, acceptLanguage);
  }

  /**
   * Reads the contracts domain's entry point.
   *
   * @param request the admitted request
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param acceptLanguage the caller's language
   * @return the entry point, {@code 304} when the client holds its version, or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_CONTRACTS)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> contracts(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return entry(CatalogDomain.CONTRACTS, request, ifNoneMatch, acceptLanguage);
  }

  /**
   * Reads one page of a contracts snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @GetMapping(
      ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_CONTRACTS + ExchangeRoutes.CATALOG_PAGE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> contractsPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return page(CatalogDomain.CONTRACTS, version, page, request, acceptLanguage);
  }

  /**
   * Reads the contract scenarios domain's entry point.
   *
   * @param request the admitted request
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param acceptLanguage the caller's language
   * @return the entry point, {@code 304} when the client holds its version, or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_CONTRACT_SCENARIOS)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> contractScenarios(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return entry(CatalogDomain.CONTRACT_SCENARIOS, request, ifNoneMatch, acceptLanguage);
  }

  /**
   * Reads one page of a contract scenarios snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @GetMapping(
      ExchangeRoutes.GATEWAY
          + ExchangeRoutes.CATALOG_CONTRACT_SCENARIOS
          + ExchangeRoutes.CATALOG_PAGE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> contractScenariosPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return page(CatalogDomain.CONTRACT_SCENARIOS, version, page, request, acceptLanguage);
  }

  /**
   * Reads the factions domain's entry point.
   *
   * @param request the admitted request
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param acceptLanguage the caller's language
   * @return the entry point, {@code 304} when the client holds its version, or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_FACTIONS)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> factions(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return entry(CatalogDomain.FACTIONS, request, ifNoneMatch, acceptLanguage);
  }

  /**
   * Reads one page of a factions snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @GetMapping(
      ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_FACTIONS + ExchangeRoutes.CATALOG_PAGE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> factionsPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return page(CatalogDomain.FACTIONS, version, page, request, acceptLanguage);
  }

  /**
   * Reads the ships domain's entry point.
   *
   * @param request the admitted request
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param acceptLanguage the caller's language
   * @return the entry point, {@code 304} when the client holds its version, or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_SHIPS)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> ships(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return entry(CatalogDomain.SHIPS, request, ifNoneMatch, acceptLanguage);
  }

  /**
   * Reads one page of a ships snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_SHIPS + ExchangeRoutes.CATALOG_PAGE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> shipsPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return page(CatalogDomain.SHIPS, version, page, request, acceptLanguage);
  }

  /**
   * Reads the loadouts domain's entry point.
   *
   * @param request the admitted request
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param acceptLanguage the caller's language
   * @return the entry point, {@code 304} when the client holds its version, or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_LOADOUTS)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> loadouts(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return entry(CatalogDomain.LOADOUTS, request, ifNoneMatch, acceptLanguage);
  }

  /**
   * Reads one page of a loadouts snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @GetMapping(
      ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_LOADOUTS + ExchangeRoutes.CATALOG_PAGE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> loadoutsPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return page(CatalogDomain.LOADOUTS, version, page, request, acceptLanguage);
  }

  /**
   * Reads the starmap domain's entry point.
   *
   * @param request the admitted request
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param acceptLanguage the caller's language
   * @return the entry point, {@code 304} when the client holds its version, or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_STARMAP)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> starmap(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return entry(CatalogDomain.STARMAP, request, ifNoneMatch, acceptLanguage);
  }

  /**
   * Reads one page of a starmap snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_STARMAP + ExchangeRoutes.CATALOG_PAGE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> starmapPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return page(CatalogDomain.STARMAP, version, page, request, acceptLanguage);
  }

  /**
   * Reads the shops domain's entry point.
   *
   * @param request the admitted request
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param acceptLanguage the caller's language
   * @return the entry point, {@code 304} when the client holds its version, or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_SHOPS)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> shops(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false)
          String ifNoneMatch,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return entry(CatalogDomain.SHOPS, request, ifNoneMatch, acceptLanguage);
  }

  /**
   * Reads one page of a shops snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @GetMapping(ExchangeRoutes.GATEWAY + ExchangeRoutes.CATALOG_SHOPS + ExchangeRoutes.CATALOG_PAGE)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> shopsPage(
      @NotNull @PathVariable String version,
      @NotNull @PathVariable String page,
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return page(CatalogDomain.SHOPS, version, page, request, acceptLanguage);
  }

  /**
   * Relays a domain's entry point, checks it and tags it with its version.
   *
   * @param domain the domain
   * @param request the admitted request
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param acceptLanguage the caller's language
   * @return the entry point, {@code 304} when an entity tag matches its version, or a problem
   */
  private @NotNull ResponseEntity<?> entry(
      @NotNull CatalogDomain domain,
      @NotNull HttpServletRequest request,
      @Nullable String ifNoneMatch,
      @Nullable String acceptLanguage) {
    ResponseEntity<?> answer =
        responses.read(BACKEND_DOMAINS + domain.getSlug(), ENTRY_SCHEMA, request, acceptLanguage);
    if (!(answer.getBody() instanceof JsonNode body)) {
      return answer;
    }
    ETag etag = new ETag(String.valueOf(body.get(VERSION_FIELD).longValue()), false);
    if (holds(ifNoneMatch, etag)) {
      return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
          .eTag(etag.formattedTag())
          .header(HttpHeaders.CACHE_CONTROL, ENTRY_CACHE_CONTROL)
          .build();
    }
    return ResponseEntity.ok()
        .eTag(etag.formattedTag())
        .header(HttpHeaders.CACHE_CONTROL, ENTRY_CACHE_CONTROL)
        .contentType(MediaType.APPLICATION_JSON)
        .body(body);
  }

  /**
   * Checks a page request's version and page, relays it and checks the page.
   *
   * @param domain the domain
   * @param version the raw snapshot version
   * @param page the raw page number
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page, {@code 404 NOT_FOUND} for a malformed version or page, or a problem
   */
  private @NotNull ResponseEntity<?> page(
      @NotNull CatalogDomain domain,
      @NotNull String version,
      @NotNull String page,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    if (!ExchangeRoutes.CATALOG_VERSION.matcher(version).matches()
        || !PAGE.matcher(page).matches()) {
      return responses.problem(
          HttpStatus.NOT_FOUND.value(), ExchangeRefusals.NOT_FOUND, NOT_FOUND_DETAIL);
    }
    ResponseEntity<?> answer =
        responses.read(
            BACKEND_DOMAINS + domain.getSlug() + BACKEND_VERSION + version + "/" + page,
            domain.getPageSchema(),
            request,
            acceptLanguage);
    if (!(answer.getBody() instanceof JsonNode body)) {
      return answer;
    }
    return ResponseEntity.ok()
        .header(HttpHeaders.CACHE_CONTROL, PAGE_CACHE_CONTROL)
        .contentType(MediaType.APPLICATION_JSON)
        .body(body);
  }

  /**
   * Tells whether the client already holds a version, compared weakly as {@code If-None-Match}
   * demands (RFC 9110, section 13.1.2).
   *
   * @param ifNoneMatch the raw {@code If-None-Match}, or {@code null}
   * @param current the version's entity tag
   * @return {@code true} for {@code *} or an entity tag with the same opaque value
   */
  static boolean holds(@Nullable String ifNoneMatch, @NotNull ETag current) {
    return ifNoneMatch != null
        && ETag.parse(ifNoneMatch).stream()
            .anyMatch(tag -> tag.isWildcard() || tag.compare(current, false));
  }

  /** A catalogue domain the gateway serves, with its backend slug and its page schema. */
  @Getter
  @RequiredArgsConstructor
  private enum CatalogDomain {

    /** The manufacturers (REQ-CATX-011). */
    MANUFACTURERS("manufacturers", "catalog-page.schema.json#/$defs/manufacturersPage"),

    /** The items (REQ-CATX-013). */
    ITEMS("items", "catalog-page.schema.json#/$defs/itemsPage"),

    /** The blueprints with their pool slots (REQ-CATX-018). */
    BLUEPRINTS("blueprints", "catalog-page.schema.json#/$defs/blueprintsPage"),

    /** The commodities with their resource groups (REQ-CATX-019). */
    COMMODITIES("commodities", "catalog-page.schema.json#/$defs/commoditiesPage"),

    /** The blueprint pools (REQ-CATX-020). */
    BLUEPRINT_POOLS("blueprint-pools", "catalog-page.schema.json#/$defs/blueprintPoolsPage"),

    /** The contracts (REQ-CATX-021). */
    CONTRACTS("contracts", "catalog-page.schema.json#/$defs/contractsPage"),

    /** The contract scenarios (REQ-CATX-022). */
    CONTRACT_SCENARIOS(
        "contract-scenarios", "catalog-page.schema.json#/$defs/contractScenariosPage"),

    /** The factions (REQ-CATX-023). */
    FACTIONS("factions", "catalog-page.schema.json#/$defs/factionsPage"),

    /** The ships and vehicles with their paints (REQ-CATX-024). */
    SHIPS("ships", "catalog-page.schema.json#/$defs/shipsPage"),

    /** The default loadouts of the ships and vehicles (REQ-CATX-025). */
    LOADOUTS("loadouts", "catalog-page.schema.json#/$defs/loadoutsPage"),

    /** The starmap objects (REQ-CATX-026). */
    STARMAP("starmap", "catalog-page.schema.json#/$defs/starmapPage"),

    /** The shops with their item lists, member variant only (REQ-CATX-027). */
    SHOPS("shops", "catalog-page.schema.json#/$defs/shopsPage");

    /** The domain's name in the backend's paths. */
    private final @NotNull String slug;

    /** The schema of the domain's member pages. */
    private final @NotNull String pageSchema;
  }
}
