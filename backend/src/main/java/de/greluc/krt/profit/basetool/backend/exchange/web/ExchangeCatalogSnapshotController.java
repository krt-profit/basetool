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
 * The member variant of the catalogue snapshots, one entry point and one page route per domain,
 * each behind that domain's read capability; reachable only from the ingest gateway acting for a
 * member (REQ-CATX-001, REQ-CATX-004, REQ-CATX-005).
 */
@RestController
@RequestMapping("/api/v1/exchange/catalog/domains")
@RequiredArgsConstructor
@Tag(name = "Exchange — catalogue", description = "Reference data for approved external clients")
public class ExchangeCatalogSnapshotController {

  private final ExchangeCatalogSnapshotReader reader;

  /**
   * Returns the entry point of the manufacturers' current snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/manufacturers", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.manufacturers.read', authentication)")
  @Operation(
      summary = "Exchange: the manufacturers catalogue's entry point",
      description =
          "Gateway-only. The current snapshot version with its page URLs, freshness, attribution"
              + " and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> manufacturers() {
    return entry(ExchangeCatalogDomain.MANUFACTURERS);
  }

  /**
   * Returns one page of a manufacturers snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(
      value = "/manufacturers/v/{version}/{page}",
      produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.manufacturers.read', authentication)")
  @Operation(
      summary = "Exchange: a page of the manufacturers catalogue",
      description =
          "Gateway-only. One immutable page of a current or recently superseded snapshot"
              + " version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> manufacturersPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.MANUFACTURERS, version, page);
  }

  /**
   * Returns the entry point of the items' current snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/items", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.items.read', authentication)")
  @Operation(
      summary = "Exchange: the items catalogue's entry point",
      description =
          "Gateway-only. The current snapshot version with its page URLs, freshness, attribution"
              + " and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> items() {
    return entry(ExchangeCatalogDomain.ITEMS);
  }

  /**
   * Returns one page of an items snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(value = "/items/v/{version}/{page}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.items.read', authentication)")
  @Operation(
      summary = "Exchange: a page of the items catalogue",
      description =
          "Gateway-only. One immutable page of a current or recently superseded snapshot"
              + " version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> itemsPage(@PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.ITEMS, version, page);
  }

  /**
   * Returns the entry point of the blueprints' current snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/blueprints", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.blueprints.read', authentication)")
  @Operation(
      summary = "Exchange: the blueprints catalogue's entry point",
      description =
          "Gateway-only. The current snapshot version with its page URLs, freshness, attribution"
              + " and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> blueprints() {
    return entry(ExchangeCatalogDomain.BLUEPRINTS);
  }

  /**
   * Returns one page of a blueprints snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(value = "/blueprints/v/{version}/{page}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.blueprints.read', authentication)")
  @Operation(
      summary = "Exchange: a page of the blueprints catalogue",
      description =
          "Gateway-only. One immutable page of a current or recently superseded snapshot"
              + " version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> blueprintsPage(@PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.BLUEPRINTS, version, page);
  }

  /**
   * Returns the entry point of the blueprint pools' current snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/blueprint-pools", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.blueprints.read', authentication)")
  @Operation(
      summary = "Exchange: the blueprint pools catalogue's entry point",
      description =
          "Gateway-only. The current snapshot version with its page URLs, freshness, attribution"
              + " and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> blueprintPools() {
    return entry(ExchangeCatalogDomain.BLUEPRINT_POOLS);
  }

  /**
   * Returns one page of a blueprint pools snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(
      value = "/blueprint-pools/v/{version}/{page}",
      produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.blueprints.read', authentication)")
  @Operation(
      summary = "Exchange: a page of the blueprint pools catalogue",
      description =
          "Gateway-only. One immutable page of a current or recently superseded snapshot"
              + " version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> blueprintPoolsPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.BLUEPRINT_POOLS, version, page);
  }

  /**
   * Returns the entry point of the commodities' current snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/commodities", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.commodities.read', authentication)")
  @Operation(
      summary = "Exchange: the commodities catalogue's entry point",
      description =
          "Gateway-only. The current snapshot version with its page URLs, freshness, attribution"
              + " and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> commodities() {
    return entry(ExchangeCatalogDomain.COMMODITIES);
  }

  /**
   * Returns one page of a commodities snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(
      value = "/commodities/v/{version}/{page}",
      produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.commodities.read', authentication)")
  @Operation(
      summary = "Exchange: a page of the commodities catalogue",
      description =
          "Gateway-only. One immutable page of a current or recently superseded snapshot"
              + " version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> commoditiesPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.COMMODITIES, version, page);
  }

  /**
   * Returns the entry point of the contracts' current snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/contracts", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.contracts.read', authentication)")
  @Operation(
      summary = "Exchange: the contracts catalogue's entry point",
      description =
          "Gateway-only. The current snapshot version with its page URLs, freshness, attribution"
              + " and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> contracts() {
    return entry(ExchangeCatalogDomain.CONTRACTS);
  }

  /**
   * Returns one page of a contracts snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(value = "/contracts/v/{version}/{page}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.contracts.read', authentication)")
  @Operation(
      summary = "Exchange: a page of the contracts catalogue",
      description =
          "Gateway-only. One immutable page of a current or recently superseded snapshot"
              + " version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> contractsPage(@PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.CONTRACTS, version, page);
  }

  /**
   * Returns the entry point of the contract scenarios' current snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/contract-scenarios", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.contracts.read', authentication)")
  @Operation(
      summary = "Exchange: the contract scenarios catalogue's entry point",
      description =
          "Gateway-only. The current snapshot version with its page URLs, freshness, attribution"
              + " and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> contractScenarios() {
    return entry(ExchangeCatalogDomain.CONTRACT_SCENARIOS);
  }

  /**
   * Returns one page of a contract scenarios snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(
      value = "/contract-scenarios/v/{version}/{page}",
      produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.contracts.read', authentication)")
  @Operation(
      summary = "Exchange: a page of the contract scenarios catalogue",
      description =
          "Gateway-only. One immutable page of a current or recently superseded snapshot"
              + " version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> contractScenariosPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.CONTRACT_SCENARIOS, version, page);
  }

  /**
   * Returns the entry point of the factions' current snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/factions", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.factions.read', authentication)")
  @Operation(
      summary = "Exchange: the factions catalogue's entry point",
      description =
          "Gateway-only. The current snapshot version with its page URLs, freshness, attribution"
              + " and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> factions() {
    return entry(ExchangeCatalogDomain.FACTIONS);
  }

  /**
   * Returns one page of a factions snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(value = "/factions/v/{version}/{page}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.factions.read', authentication)")
  @Operation(
      summary = "Exchange: a page of the factions catalogue",
      description =
          "Gateway-only. One immutable page of a current or recently superseded snapshot"
              + " version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> factionsPage(@PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.FACTIONS, version, page);
  }

  /**
   * Returns the entry point of the ships' current snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/ships", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.ships.read', authentication)")
  @Operation(
      summary = "Exchange: the ships catalogue's entry point",
      description =
          "Gateway-only. The current snapshot version with its page URLs, freshness, attribution"
              + " and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> catalogShips() {
    return entry(ExchangeCatalogDomain.SHIPS);
  }

  /**
   * Returns one page of a ships snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(value = "/ships/v/{version}/{page}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.ships.read', authentication)")
  @Operation(
      summary = "Exchange: a page of the ships catalogue",
      description =
          "Gateway-only. One immutable page of a current or recently superseded snapshot"
              + " version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> catalogShipsPage(
      @PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.SHIPS, version, page);
  }

  /**
   * Returns the entry point of the loadouts' current snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/loadouts", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.loadouts.read', authentication)")
  @Operation(
      summary = "Exchange: the loadouts catalogue's entry point",
      description =
          "Gateway-only. The current snapshot version with its page URLs, freshness, attribution"
              + " and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> loadouts() {
    return entry(ExchangeCatalogDomain.LOADOUTS);
  }

  /**
   * Returns one page of a loadouts snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(value = "/loadouts/v/{version}/{page}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.loadouts.read', authentication)")
  @Operation(
      summary = "Exchange: a page of the loadouts catalogue",
      description =
          "Gateway-only. One immutable page of a current or recently superseded snapshot"
              + " version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> loadoutsPage(@PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.LOADOUTS, version, page);
  }

  /**
   * Returns the entry point of the starmap objects' current snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/starmap", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.starmap.read', authentication)")
  @Operation(
      summary = "Exchange: the starmap catalogue's entry point",
      description =
          "Gateway-only. The current snapshot version with its page URLs, freshness, attribution"
              + " and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> starmap() {
    return entry(ExchangeCatalogDomain.STARMAP);
  }

  /**
   * Returns one page of a starmap snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(value = "/starmap/v/{version}/{page}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.starmap.read', authentication)")
  @Operation(
      summary = "Exchange: a page of the starmap catalogue",
      description =
          "Gateway-only. One immutable page of a current or recently superseded snapshot"
              + " version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> starmapPage(@PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.STARMAP, version, page);
  }

  /**
   * Returns the entry point of the shops' current snapshot.
   *
   * @return the entry point document
   */
  @NotNull
  @GetMapping(value = "/shops", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.shops.read', authentication)")
  @Operation(
      summary = "Exchange: the shops catalogue's entry point",
      description =
          "Gateway-only. The current snapshot version with its page URLs, freshness, attribution"
              + " and redirects.")
  @ApiResponse(responseCode = "200", description = "The entry point")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<String> shops() {
    return entry(ExchangeCatalogDomain.SHOPS);
  }

  /**
   * Returns one page of a shops snapshot version.
   *
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page document as stored
   */
  @NotNull
  @GetMapping(value = "/shops/v/{version}/{page}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("@exchangeGate.allows('exchange.catalog.shops.read', authentication)")
  @Operation(
      summary = "Exchange: a page of the shops catalogue",
      description =
          "Gateway-only. One immutable page of a current or recently superseded snapshot"
              + " version.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "403", description = "Not relayed, or the domain is not granted")
  @ApiResponse(responseCode = "404", description = "A version ahead, or no such page")
  @ApiResponse(responseCode = "410", description = "Version expired (CATALOG_VERSION_EXPIRED)")
  @ApiResponse(responseCode = "503", description = "No snapshot built yet (CATALOG_NOT_READY)")
  public ResponseEntity<byte[]> shopsPage(@PathVariable long version, @PathVariable int page) {
    return page(ExchangeCatalogDomain.SHOPS, version, page);
  }

  /**
   * Answers a domain's entry point.
   *
   * @param domain the domain
   * @return the entry point as JSON
   */
  @NotNull
  private ResponseEntity<String> entry(@NotNull ExchangeCatalogDomain domain) {
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_JSON)
        .body(reader.entry(domain, ExchangeCatalogVariant.MEMBER));
  }

  /**
   * Answers one page of a domain's snapshot version.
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
        .body(reader.page(domain, ExchangeCatalogVariant.MEMBER, version, page));
  }
}
