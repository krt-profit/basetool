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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogDomain;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogSnapshotReader;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogVariant;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The public variant of the catalogue snapshots, one entry point and one page route per domain that
 * has a public variant, so none for the shops (REQ-CATX-027); reachable only from the ingest
 * gateway in its own name, never acting for a member, and only while the global exchange switch is
 * on (REQ-CATX-002, REQ-CATX-016).
 */
@RestController
@RequestMapping(ExchangePublicCatalogSnapshotController.PATH)
@RequiredArgsConstructor
@Tag(name = "Exchange — catalogue", description = "Reference data for approved external clients")
public class ExchangePublicCatalogSnapshotController {

  /** The backend path the gateway relays the public catalogue route to. */
  public static final String PATH = "/api/v1/exchange/public/catalog/domains";

  /** The gate of every route: the gateway's own identity and the global switch. */
  static final String GATE = "hasRole('INGEST_GATEWAY') and @exchangeGate.allowsPublicCatalog()";

  private final ExchangeCatalogSnapshotReader reader;

  /**
   * Returns the entry point of the manufacturers' current public snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/manufacturers", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: the public manufacturers catalogue's entry point",
      description =
          "Gateway-only, in the gateway's own name. The current public snapshot version with its"
              + " page URLs, freshness, P4K attribution and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> publicManufacturers() {
    return entry(ExchangeCatalogDomain.MANUFACTURERS);
  }

  /**
   * Returns one page of a public manufacturers snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(
      value = "/manufacturers/v/{version}/{page}",
      produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: a page of the public manufacturers catalogue",
      description =
          "Gateway-only, in the gateway's own name. One immutable page of a current or recently"
              + " superseded public snapshot version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> publicManufacturersPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.MANUFACTURERS, version, page);
  }

  /**
   * Returns the entry point of the items' current public snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/items", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: the public items catalogue's entry point",
      description =
          "Gateway-only, in the gateway's own name. The current public snapshot version with its"
              + " page URLs, freshness, P4K attribution and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> publicItems() {
    return entry(ExchangeCatalogDomain.ITEMS);
  }

  /**
   * Returns one page of a public items snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(value = "/items/v/{version}/{page}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: a page of the public items catalogue",
      description =
          "Gateway-only, in the gateway's own name. One immutable page of a current or recently"
              + " superseded public snapshot version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> publicItemsPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.ITEMS, version, page);
  }

  /**
   * Returns the entry point of the blueprints' current public snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/blueprints", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: the public blueprints catalogue's entry point",
      description =
          "Gateway-only, in the gateway's own name. The current public snapshot version with its"
              + " page URLs, freshness, P4K attribution and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> publicBlueprints() {
    return entry(ExchangeCatalogDomain.BLUEPRINTS);
  }

  /**
   * Returns one page of a public blueprints snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(value = "/blueprints/v/{version}/{page}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: a page of the public blueprints catalogue",
      description =
          "Gateway-only, in the gateway's own name. One immutable page of a current or recently"
              + " superseded public snapshot version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> publicBlueprintsPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.BLUEPRINTS, version, page);
  }

  /**
   * Returns the entry point of the commodities' current public snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/commodities", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: the public commodities catalogue's entry point",
      description =
          "Gateway-only, in the gateway's own name. The current public snapshot version with its"
              + " page URLs, freshness, P4K attribution and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> publicCommodities() {
    return entry(ExchangeCatalogDomain.COMMODITIES);
  }

  /**
   * Returns one page of a public commodities snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(
      value = "/commodities/v/{version}/{page}",
      produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: a page of the public commodities catalogue",
      description =
          "Gateway-only, in the gateway's own name. One immutable page of a current or recently"
              + " superseded public snapshot version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> publicCommoditiesPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.COMMODITIES, version, page);
  }

  /**
   * Returns the entry point of the blueprint pools' current public snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/blueprint-pools", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: the public blueprint pools catalogue's entry point",
      description =
          "Gateway-only, in the gateway's own name. The current public snapshot version with its"
              + " page URLs, freshness, P4K attribution and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> publicBlueprintPools() {
    return entry(ExchangeCatalogDomain.BLUEPRINT_POOLS);
  }

  /**
   * Returns one page of a public blueprint pools snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(
      value = "/blueprint-pools/v/{version}/{page}",
      produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: a page of the public blueprint pools catalogue",
      description =
          "Gateway-only, in the gateway's own name. One immutable page of a current or recently"
              + " superseded public snapshot version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> publicBlueprintPoolsPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.BLUEPRINT_POOLS, version, page);
  }

  /**
   * Returns the entry point of the contracts' current public snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/contracts", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: the public contracts catalogue's entry point",
      description =
          "Gateway-only, in the gateway's own name. The current public snapshot version with its"
              + " page URLs, freshness, P4K attribution and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> publicContracts() {
    return entry(ExchangeCatalogDomain.CONTRACTS);
  }

  /**
   * Returns one page of a public contracts snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(value = "/contracts/v/{version}/{page}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: a page of the public contracts catalogue",
      description =
          "Gateway-only, in the gateway's own name. One immutable page of a current or recently"
              + " superseded public snapshot version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> publicContractsPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.CONTRACTS, version, page);
  }

  /**
   * Returns the entry point of the contract scenarios' current public snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/contract-scenarios", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: the public contract scenarios catalogue's entry point",
      description =
          "Gateway-only, in the gateway's own name. The current public snapshot version with its"
              + " page URLs, freshness, P4K attribution and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> publicContractScenarios() {
    return entry(ExchangeCatalogDomain.CONTRACT_SCENARIOS);
  }

  /**
   * Returns one page of a public contract scenarios snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(
      value = "/contract-scenarios/v/{version}/{page}",
      produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: a page of the public contract scenarios catalogue",
      description =
          "Gateway-only, in the gateway's own name. One immutable page of a current or recently"
              + " superseded public snapshot version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> publicContractScenariosPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.CONTRACT_SCENARIOS, version, page);
  }

  /**
   * Returns the entry point of the factions' current public snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/factions", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: the public factions catalogue's entry point",
      description =
          "Gateway-only, in the gateway's own name. The current public snapshot version with its"
              + " page URLs, freshness, P4K attribution and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> publicFactions() {
    return entry(ExchangeCatalogDomain.FACTIONS);
  }

  /**
   * Returns one page of a public factions snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(value = "/factions/v/{version}/{page}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: a page of the public factions catalogue",
      description =
          "Gateway-only, in the gateway's own name. One immutable page of a current or recently"
              + " superseded public snapshot version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> publicFactionsPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.FACTIONS, version, page);
  }

  /**
   * Returns the entry point of the ships' current public snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/ships", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: the public ships catalogue's entry point",
      description =
          "Gateway-only, in the gateway's own name. The current public snapshot version with its"
              + " page URLs, freshness, P4K attribution and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> publicShips() {
    return entry(ExchangeCatalogDomain.SHIPS);
  }

  /**
   * Returns one page of a public ships snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(value = "/ships/v/{version}/{page}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: a page of the public ships catalogue",
      description =
          "Gateway-only, in the gateway's own name. One immutable page of a current or recently"
              + " superseded public snapshot version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> publicShipsPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.SHIPS, version, page);
  }

  /**
   * Returns the entry point of the default loadouts' current public snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/loadouts", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: the public loadouts catalogue's entry point",
      description =
          "Gateway-only, in the gateway's own name. The current public snapshot version with its"
              + " page URLs, freshness, P4K attribution and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> publicLoadouts() {
    return entry(ExchangeCatalogDomain.LOADOUTS);
  }

  /**
   * Returns one page of a public loadouts snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(value = "/loadouts/v/{version}/{page}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: a page of the public loadouts catalogue",
      description =
          "Gateway-only, in the gateway's own name. One immutable page of a current or recently"
              + " superseded public snapshot version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> publicLoadoutsPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.LOADOUTS, version, page);
  }

  /**
   * Returns the entry point of the starmap's current public snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/starmap", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: the public starmap catalogue's entry point",
      description =
          "Gateway-only, in the gateway's own name. The current public snapshot version with its"
              + " page URLs, freshness, P4K attribution and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> publicStarmap() {
    return entry(ExchangeCatalogDomain.STARMAP);
  }

  /**
   * Returns one page of a public starmap snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(value = "/starmap/v/{version}/{page}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(GATE)
  @Operation(
      summary = "Exchange: a page of the public starmap catalogue",
      description =
          "Gateway-only, in the gateway's own name. One immutable page of a current or recently"
              + " superseded public snapshot version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not the gateway, or acting for a member")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(
      responseCode = "503",
      description = "Switched off (EXCHANGE_DISABLED), or not built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> publicStarmapPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.STARMAP, version, page);
  }

  /**
   * Answers a domain's public entry point.
   *
   * @param domain the domain
   * @return the entry point as JSON
   */
  @NotNull
  private ResponseEntity<String> entry(@NotNull ExchangeCatalogDomain domain) {
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_JSON)
        .body(reader.entry(domain, ExchangeCatalogVariant.PUBLIC));
  }

  /**
   * Answers one page of a domain's public snapshot version.
   *
   * @param domain the domain
   * @param version the snapshot version
   * @param page the page number
   * @return the page as JSON
   */
  @NotNull
  private ResponseEntity<byte[]> page(
      @NotNull ExchangeCatalogDomain domain, long version, int page) {
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_JSON)
        .body(reader.page(domain, ExchangeCatalogVariant.PUBLIC, version, page));
  }
}
