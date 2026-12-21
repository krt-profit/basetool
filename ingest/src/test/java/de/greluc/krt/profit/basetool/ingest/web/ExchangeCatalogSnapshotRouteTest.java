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

import static de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport.ok;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.jwk.ECKey;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffStagingService;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistryReader;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRevocationReader;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeCatalogTransfers;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The catalogue snapshots of every domain through both gates, with the backend relay mocked: the
 * entry point with its version as the ETag and a {@code 304} for a matching {@code If-None-Match},
 * the immutable pages checked against their domain's rows, each domain behind its own scope, the
 * checked path segments and the passed-through snapshot refusals (REQ-CATX-004, REQ-CATX-005,
 * REQ-CATX-007, REQ-CATX-013, REQ-CATX-018, REQ-CATX-019, REQ-CATX-021, REQ-CATX-023, REQ-CATX-024,
 * REQ-CATX-025, REQ-CATX-026, REQ-CATX-027).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class ExchangeCatalogSnapshotRouteTest {

  private static final String TOKEN = "catalog-token";
  private static final String CONNECT_ONLY = "catalog-connect-only-token";
  private static final String ITEMS_TOKEN = "catalog-items-token";
  private static final String CRAFTING_TOKEN = "catalog-crafting-token";
  private static final String GAME_WORLD_TOKEN = "catalog-game-world-token";
  private static final String VEHICLES_TOKEN = "catalog-vehicles-token";
  private static final String UNIVERSE_TOKEN = "catalog-universe-token";
  private static final String ENTRY = "/exchange/v1/catalog/manufacturers";
  private static final String PAGE = ENTRY + "/v/7/1";
  private static final String BACKEND_ENTRY = "/api/v1/exchange/catalog/domains/manufacturers";
  private static final String BACKEND_PAGE = BACKEND_ENTRY + "/v/7/1";
  private static final String ITEMS_ENTRY = "/exchange/v1/catalog/items";
  private static final String ITEMS_PAGE = ITEMS_ENTRY + "/v/7/1";
  private static final String BACKEND_ITEMS_ENTRY = "/api/v1/exchange/catalog/domains/items";
  private static final String BACKEND_ITEMS_PAGE = BACKEND_ITEMS_ENTRY + "/v/7/1";
  private static final String ITEMS_FIRST_PAGE = "catalog-page--itemsPage/valid/first-page.json";
  private static final String ENTRY_CACHE = "private, max-age=300";
  private static final String PAGE_CACHE = "private, max-age=604800, immutable";
  private static final String ETAG = "\"7\"";
  private static final String NO_STORE = "no-cache, no-store, max-age=0, must-revalidate";

  @Autowired private WebApplicationContext context;

  @MockitoBean private JwtDecoder jwtDecoder;
  @MockitoBean private HandoffStagingService handoffStagingService;
  @MockitoBean private ExchangeRegistryReader registryReader;
  @MockitoBean private ExchangeRevocationReader revocationReader;
  @MockitoBean private ExchangeRelay relay;
  @MockitoBean private ExchangeCatalogTransfers catalogTransfers;

  private MockMvc mockMvc;
  private ECKey key;

  @BeforeEach
  void setUp() throws Exception {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    key = ExchangeTestSupport.newKey();
    String member = UUID.randomUUID().toString();
    when(jwtDecoder.decode(TOKEN))
        .thenReturn(
            ExchangeTestSupport.token(
                TOKEN,
                "basetool-ingest",
                ExchangeTestSupport.thumbprint(key),
                member,
                "exchange.connect exchange.catalog.manufacturers.read",
                Instant.now().minusSeconds(30)));
    when(jwtDecoder.decode(CONNECT_ONLY))
        .thenReturn(
            ExchangeTestSupport.token(
                CONNECT_ONLY,
                "basetool-ingest",
                ExchangeTestSupport.thumbprint(key),
                member,
                "exchange.connect",
                Instant.now().minusSeconds(30)));
    when(jwtDecoder.decode(ITEMS_TOKEN))
        .thenReturn(
            ExchangeTestSupport.token(
                ITEMS_TOKEN,
                "basetool-ingest",
                ExchangeTestSupport.thumbprint(key),
                member,
                "exchange.connect exchange.catalog.items.read",
                Instant.now().minusSeconds(30)));
    when(jwtDecoder.decode(CRAFTING_TOKEN))
        .thenReturn(
            ExchangeTestSupport.token(
                CRAFTING_TOKEN,
                "basetool-ingest",
                ExchangeTestSupport.thumbprint(key),
                member,
                "exchange.connect exchange.catalog.blueprints.read"
                    + " exchange.catalog.commodities.read",
                Instant.now().minusSeconds(30)));
    when(jwtDecoder.decode(GAME_WORLD_TOKEN))
        .thenReturn(
            ExchangeTestSupport.token(
                GAME_WORLD_TOKEN,
                "basetool-ingest",
                ExchangeTestSupport.thumbprint(key),
                member,
                "exchange.connect exchange.catalog.contracts.read exchange.catalog.factions.read",
                Instant.now().minusSeconds(30)));
    when(jwtDecoder.decode(VEHICLES_TOKEN))
        .thenReturn(
            ExchangeTestSupport.token(
                VEHICLES_TOKEN,
                "basetool-ingest",
                ExchangeTestSupport.thumbprint(key),
                member,
                "exchange.connect exchange.catalog.ships.read exchange.catalog.loadouts.read",
                Instant.now().minusSeconds(30)));
    when(jwtDecoder.decode(UNIVERSE_TOKEN))
        .thenReturn(
            ExchangeTestSupport.token(
                UNIVERSE_TOKEN,
                "basetool-ingest",
                ExchangeTestSupport.thumbprint(key),
                member,
                "exchange.connect exchange.catalog.starmap.read exchange.catalog.shops.read",
                Instant.now().minusSeconds(30)));
    when(registryReader.current())
        .thenReturn(
            ExchangeTestSupport.registryWithLimits(
                Set.of(
                    "exchange.connect",
                    "exchange.catalog.manufacturers.read",
                    "exchange.catalog.items.read",
                    "exchange.catalog.blueprints.read",
                    "exchange.catalog.commodities.read",
                    "exchange.catalog.contracts.read",
                    "exchange.catalog.factions.read",
                    "exchange.catalog.ships.read",
                    "exchange.catalog.loadouts.read",
                    "exchange.catalog.starmap.read",
                    "exchange.catalog.shops.read"),
                "2.0.0",
                120));
    when(revocationReader.isDenied(anyString())).thenReturn(false);
  }

  @Test
  void theEntryIsRelayedCheckedAndTaggedWithItsVersion() throws Exception {
    relayEntry(
        ExchangeTestSupport.example("catalog-entry--member/valid/manufacturers-member.json"));

    call(TOKEN, ENTRY, null)
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, ETAG))
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, ENTRY_CACHE))
        .andExpect(jsonPath("$.version").value(7))
        .andExpect(jsonPath("$.pages[0]").value(PAGE))
        .andExpect(jsonPath("$.attribution.length()").value(2));
  }

  @Test
  void aMatchingIfNoneMatchIsAnsweredWithNotModifiedAndNoBody() throws Exception {
    relayEntry(
        ExchangeTestSupport.example("catalog-entry--member/valid/manufacturers-member.json"));

    for (String ifNoneMatch : List.of(ETAG, "*", "W/\"7\"", "\"3\", \"7\"")) {
      call(TOKEN, ENTRY, ifNoneMatch)
          .andExpect(status().isNotModified())
          .andExpect(header().string(HttpHeaders.ETAG, ETAG))
          .andExpect(header().string(HttpHeaders.CACHE_CONTROL, ENTRY_CACHE))
          .andExpect(content().string(""));
    }
  }

  @Test
  void anIfNoneMatchOfAnotherVersionGetsTheEntry() throws Exception {
    relayEntry(
        ExchangeTestSupport.example("catalog-entry--member/valid/manufacturers-member.json"));

    call(TOKEN, ENTRY, "\"6\"")
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, ETAG))
        .andExpect(jsonPath("$.domain").value("manufacturers"));
  }

  @Test
  void anEntryOutsideTheContractIsARelayFailureEvenForAMatchingIfNoneMatch() throws Exception {
    relayEntry(
        ExchangeTestSupport.example("catalog-entry--member/valid/manufacturers-member.json")
            .replace("\"variant\": \"MEMBER\"", "\"variant\": \"EVERYONE\""));

    call(TOKEN, ENTRY, ETAG)
        .andExpect(status().isBadGateway())
        .andExpect(header().doesNotExist(HttpHeaders.ETAG))
        .andExpect(jsonPath("$.code").value(ExchangeRelay.RELAY_FAILED));
  }

  @Test
  void aPageIsRelayedCheckedAndMarkedImmutable() throws Exception {
    when(relay.forward(eq(HttpMethod.GET), eq(BACKEND_PAGE), isNull(), any(), any()))
        .thenReturn(
            ok(
                ExchangeTestSupport.example(
                    "catalog-page--manufacturersPage/valid/first-page.json")));

    call(TOKEN, PAGE, null)
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, PAGE_CACHE))
        .andExpect(jsonPath("$.rows.length()").value(2))
        .andExpect(jsonPath("$.rows[0].code").value("AEGS"));
  }

  @Test
  void aPageRowWithAnUndeclaredPropertyIsARelayFailure() throws Exception {
    when(relay.forward(eq(HttpMethod.GET), eq(BACKEND_PAGE), isNull(), any(), any()))
        .thenReturn(
            ok(
                ExchangeTestSupport.example("catalog-page--manufacturersPage/valid/first-page.json")
                    .replace("\"code\": \"AEGS\",", "\"code\": \"AEGS\", \"nameDe\": \"Aegis\",")));

    call(TOKEN, PAGE, null)
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value(ExchangeRelay.RELAY_FAILED));
  }

  @Test
  void aVersionOrPageOutsideItsPatternIsNotFoundBeforeTheRelay() throws Exception {
    for (String path :
        List.of(
            ENTRY + "/v/0/1",
            ENTRY + "/v/07/1",
            ENTRY + "/v/1234567890123456789/1",
            ENTRY + "/v/-1/1",
            ENTRY + "/v/7/0",
            ENTRY + "/v/7/1234567",
            ENTRY + "/v/7/x")) {
      call(TOKEN, path, null)
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void theLargestVersionAndPageThePatternsAdmitAreRelayed() throws Exception {
    String target = BACKEND_ENTRY + "/v/999999999999999999/999999";
    when(relay.forward(eq(HttpMethod.GET), eq(target), isNull(), any(), any()))
        .thenReturn(
            ok(ExchangeTestSupport.example("catalog-page--manufacturersPage/valid/empty.json")));

    call(TOKEN, ENTRY + "/v/999999999999999999/999999", null).andExpect(status().isOk());
  }

  @Test
  void anExpiredVersionPassesThroughAsGone() throws Exception {
    when(relay.forward(eq(HttpMethod.GET), eq(BACKEND_PAGE), isNull(), any(), any()))
        .thenReturn(
            new ExchangeRelay.Result(
                410,
                null,
                "CATALOG_VERSION_EXPIRED",
                "The catalogue version expired; fetch the entry point again."));

    call(TOKEN, PAGE, null)
        .andExpect(status().isGone())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
        .andExpect(jsonPath("$.code").value("CATALOG_VERSION_EXPIRED"));
  }

  @Test
  void aDomainWithoutASnapshotPassesThroughWithItsRetryAfter() throws Exception {
    when(relay.forward(eq(HttpMethod.GET), eq(BACKEND_ENTRY), isNull(), any(), any()))
        .thenReturn(
            new ExchangeRelay.Result(
                503,
                null,
                "CATALOG_NOT_READY",
                "The catalogue domain has no snapshot yet; retry after Retry-After."));

    call(TOKEN, ENTRY, null)
        .andExpect(status().isServiceUnavailable())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "900"))
        .andExpect(header().doesNotExist(HttpHeaders.ETAG))
        .andExpect(jsonPath("$.code").value("CATALOG_NOT_READY"));
  }

  @Test
  void aDomainWithoutARouteIsNotFound() throws Exception {
    call(TOKEN, "/exchange/v1/catalog/vehicles", null)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void theItemsEntryIsRelayedToTheItemsDomainAndTaggedWithItsVersion() throws Exception {
    when(relay.forward(eq(HttpMethod.GET), eq(BACKEND_ITEMS_ENTRY), isNull(), any(), any()))
        .thenReturn(
            ok(ExchangeTestSupport.example("catalog-entry--member/valid/items-member.json")));

    call(ITEMS_TOKEN, ITEMS_ENTRY, null)
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, ETAG))
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, ENTRY_CACHE))
        .andExpect(jsonPath("$.domain").value("items"))
        .andExpect(jsonPath("$.pages[0]").value(ITEMS_PAGE));
    call(ITEMS_TOKEN, ITEMS_ENTRY, ETAG).andExpect(status().isNotModified());
  }

  @Test
  void anItemsPageIsRelayedCheckedAgainstTheItemsRowsAndMarkedImmutable() throws Exception {
    when(relay.forward(eq(HttpMethod.GET), eq(BACKEND_ITEMS_PAGE), isNull(), any(), any()))
        .thenReturn(ok(ExchangeTestSupport.example(ITEMS_FIRST_PAGE)));

    call(ITEMS_TOKEN, ITEMS_PAGE, null)
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, PAGE_CACHE))
        .andExpect(jsonPath("$.domain").value("items"))
        .andExpect(jsonPath("$.rows[0].className").value("POWR_ACOM_S01_LumaCore"))
        .andExpect(jsonPath("$.rows[0].stats[0].property").value("POWER_GENERATION"))
        .andExpect(jsonPath("$.rows[0].defaultMounts[0].editable").value(1));
  }

  @Test
  void anItemsPageWithAnUndeclaredNestedPropertyIsARelayFailure() throws Exception {
    when(relay.forward(eq(HttpMethod.GET), eq(BACKEND_ITEMS_PAGE), isNull(), any(), any()))
        .thenReturn(
            ok(
                ExchangeTestSupport.example(ITEMS_FIRST_PAGE)
                    .replace(
                        "\"property\": \"POWER_GENERATION\",",
                        "\"property\": \"POWER_GENERATION\", \"unit\": \"SEGMENTS\",")));

    call(ITEMS_TOKEN, ITEMS_PAGE, null)
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value(ExchangeRelay.RELAY_FAILED));
  }

  @Test
  void aManufacturersPageAnsweredForTheItemsRouteIsARelayFailure() throws Exception {
    when(relay.forward(eq(HttpMethod.GET), eq(BACKEND_ITEMS_PAGE), isNull(), any(), any()))
        .thenReturn(
            ok(
                ExchangeTestSupport.example(
                    "catalog-page--manufacturersPage/valid/first-page.json")));

    call(ITEMS_TOKEN, ITEMS_PAGE, null)
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value(ExchangeRelay.RELAY_FAILED));
  }

  @Test
  void eachDomainsScopeOpensOnlyThatDomain() throws Exception {
    call(TOKEN, ITEMS_ENTRY, null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(TOKEN, ITEMS_PAGE, null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(ITEMS_TOKEN, ENTRY, null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void theCraftingDomainsEntriesAndPagesAreRelayedToTheirOwnDomains() throws Exception {
    assertRelayed(
        CRAFTING_TOKEN,
        Map.of(
            "blueprints", "blueprintsPage",
            "commodities", "commoditiesPage",
            "blueprint-pools", "blueprintPoolsPage"));
  }

  @Test
  void theContractAndFactionDomainsEntriesAndPagesAreRelayedToTheirOwnDomains() throws Exception {
    assertRelayed(
        GAME_WORLD_TOKEN,
        Map.of(
            "contracts", "contractsPage",
            "contract-scenarios", "contractScenariosPage",
            "factions", "factionsPage"));
  }

  @Test
  void aFactionsPageAnsweredForTheContractsRouteIsARelayFailure() throws Exception {
    when(relay.forward(
            eq(HttpMethod.GET),
            eq("/api/v1/exchange/catalog/domains/contracts/v/7/1"),
            isNull(),
            any(),
            any()))
        .thenReturn(
            ok(ExchangeTestSupport.example("catalog-page--factionsPage/valid/first-page.json")));

    call(GAME_WORLD_TOKEN, "/exchange/v1/catalog/contracts/v/7/1", null)
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value(ExchangeRelay.RELAY_FAILED));
  }

  @Test
  void theContractsAndFactionsScopesOpenNoOtherDomain() throws Exception {
    call(CRAFTING_TOKEN, "/exchange/v1/catalog/contracts", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(CRAFTING_TOKEN, "/exchange/v1/catalog/contract-scenarios/v/7/1", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(ITEMS_TOKEN, "/exchange/v1/catalog/factions/v/7/1", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(GAME_WORLD_TOKEN, "/exchange/v1/catalog/blueprints", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void theShipAndLoadoutDomainsEntriesAndPagesAreRelayedToTheirOwnDomains() throws Exception {
    assertRelayed(VEHICLES_TOKEN, Map.of("ships", "shipsPage", "loadouts", "loadoutsPage"));
  }

  @Test
  void theStarmapAndShopDomainsEntriesAndPagesAreRelayedToTheirOwnDomains() throws Exception {
    assertRelayed(UNIVERSE_TOKEN, Map.of("starmap", "starmapPage", "shops", "shopsPage"));
  }

  @Test
  void aStarmapPageAnsweredForTheShopsRouteIsARelayFailure() throws Exception {
    when(relay.forward(
            eq(HttpMethod.GET),
            eq("/api/v1/exchange/catalog/domains/shops/v/7/1"),
            isNull(),
            any(),
            any()))
        .thenReturn(
            ok(ExchangeTestSupport.example("catalog-page--starmapPage/valid/first-page.json")));

    call(UNIVERSE_TOKEN, "/exchange/v1/catalog/shops/v/7/1", null)
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value(ExchangeRelay.RELAY_FAILED));
  }

  @Test
  void theStarmapAndShopsScopesOpenNoOtherDomain() throws Exception {
    call(VEHICLES_TOKEN, "/exchange/v1/catalog/starmap", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(GAME_WORLD_TOKEN, "/exchange/v1/catalog/starmap/v/7/1", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(ITEMS_TOKEN, "/exchange/v1/catalog/shops", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(VEHICLES_TOKEN, "/exchange/v1/catalog/shops/v/7/1", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(UNIVERSE_TOKEN, "/exchange/v1/catalog/ships", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(UNIVERSE_TOKEN, "/exchange/v1/catalog/items/v/7/1", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void aLoadoutsPageAnsweredForTheShipsRouteIsARelayFailure() throws Exception {
    when(relay.forward(
            eq(HttpMethod.GET),
            eq("/api/v1/exchange/catalog/domains/ships/v/7/1"),
            isNull(),
            any(),
            any()))
        .thenReturn(
            ok(ExchangeTestSupport.example("catalog-page--loadoutsPage/valid/first-page.json")));

    call(VEHICLES_TOKEN, "/exchange/v1/catalog/ships/v/7/1", null)
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value(ExchangeRelay.RELAY_FAILED));
  }

  @Test
  void theShipsAndLoadoutsScopesOpenNoOtherDomain() throws Exception {
    call(GAME_WORLD_TOKEN, "/exchange/v1/catalog/ships", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(ITEMS_TOKEN, "/exchange/v1/catalog/ships/v/7/1", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(ITEMS_TOKEN, "/exchange/v1/catalog/loadouts", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(CRAFTING_TOKEN, "/exchange/v1/catalog/loadouts/v/7/1", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(VEHICLES_TOKEN, "/exchange/v1/catalog/items", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(VEHICLES_TOKEN, "/exchange/v1/catalog/factions/v/7/1", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void aBlueprintsPageAnsweredForTheCommoditiesRouteIsARelayFailure() throws Exception {
    when(relay.forward(
            eq(HttpMethod.GET),
            eq("/api/v1/exchange/catalog/domains/commodities/v/7/1"),
            isNull(),
            any(),
            any()))
        .thenReturn(
            ok(ExchangeTestSupport.example("catalog-page--blueprintsPage/valid/first-page.json")));

    call(CRAFTING_TOKEN, "/exchange/v1/catalog/commodities/v/7/1", null)
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value(ExchangeRelay.RELAY_FAILED));
  }

  @Test
  void theBlueprintsAndCommoditiesScopesOpenNoOtherDomain() throws Exception {
    call(ITEMS_TOKEN, "/exchange/v1/catalog/blueprints", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(ITEMS_TOKEN, "/exchange/v1/catalog/blueprint-pools/v/7/1", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(TOKEN, "/exchange/v1/catalog/commodities/v/7/1", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(CRAFTING_TOKEN, ITEMS_ENTRY, null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void aTokenWithoutTheDomainsScopeIsRefusedBeforeTheRelay() throws Exception {
    call(CONNECT_ONLY, ENTRY, null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    call(CONNECT_ONLY, PAGE, null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  /**
   * Answers the backend's entry read with a document.
   *
   * @param json the entry the backend answers
   */
  private void relayEntry(@NotNull String json) {
    when(relay.forward(eq(HttpMethod.GET), eq(BACKEND_ENTRY), isNull(), any(), any()))
        .thenReturn(ok(json));
  }

  /**
   * Calls a route with a fresh DPoP proof.
   *
   * @param token the access token to present
   * @param path the route
   * @param ifNoneMatch the {@code If-None-Match} to send, or {@code null} for none
   * @return the result
   * @throws Exception if the request fails
   */
  private ResultActions call(
      @NotNull String token, @NotNull String path, @Nullable String ifNoneMatch) throws Exception {
    return ExchangeTestSupport.call(
        mockMvc,
        key,
        token,
        HttpMethod.GET,
        path,
        null,
        "VerseKit/2.1.0",
        null,
        request -> {
          if (ifNoneMatch != null) {
            request.header(HttpHeaders.IF_NONE_MATCH, ifNoneMatch);
          }
        });
  }

  /**
   * Relays each domain's entry point and first page with the given token and checks both answers.
   *
   * @param token the bearer token holding the domains' scopes
   * @param pageDefs the page definition of each domain, by slug
   * @throws Exception when a call fails
   */
  private void assertRelayed(String token, Map<String, String> pageDefs) throws Exception {
    for (Map.Entry<String, String> pageDef : pageDefs.entrySet()) {
      String domain = pageDef.getKey();
      String entry = "/exchange/v1/catalog/" + domain;
      String backend = "/api/v1/exchange/catalog/domains/" + domain;
      when(relay.forward(eq(HttpMethod.GET), eq(backend), isNull(), any(), any()))
          .thenReturn(
              ok(
                  ExchangeTestSupport.example(
                      "catalog-entry--member/valid/" + domain + "-member.json")));
      when(relay.forward(eq(HttpMethod.GET), eq(backend + "/v/7/1"), isNull(), any(), any()))
          .thenReturn(
              ok(
                  ExchangeTestSupport.example(
                      "catalog-page--" + pageDef.getValue() + "/valid/first-page.json")));

      call(token, entry, null)
          .andExpect(status().isOk())
          .andExpect(header().string(HttpHeaders.ETAG, ETAG))
          .andExpect(jsonPath("$.domain").value(domain))
          .andExpect(jsonPath("$.pages[0]").value(entry + "/v/7/1"));
      call(token, entry + "/v/7/1", null)
          .andExpect(status().isOk())
          .andExpect(header().string(HttpHeaders.CACHE_CONTROL, PAGE_CACHE))
          .andExpect(jsonPath("$.domain").value(domain))
          .andExpect(jsonPath("$.rows.length()").value(1));
    }
  }
}
