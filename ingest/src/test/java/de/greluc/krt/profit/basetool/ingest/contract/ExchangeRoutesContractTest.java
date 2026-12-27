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

package de.greluc.krt.profit.basetool.ingest.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The gateway's route table and the committed OpenAPI document name the same authenticated routes
 * with the same capabilities (REQ-XCH-001, REQ-XCH-004, REQ-CATX-028).
 */
class ExchangeRoutesContractTest {

  private static final String OPENAPI = "/api/exchange-v1.openapi.json";
  private static final Set<String> ANONYMOUS =
      Set.of("/exchange/v1/openapi.json", "/exchange/v1/schemas/{name}.schema.json");

  @Test
  void theTableMatchesTheDocumentRouteForRouteAndScopeForScope() throws IOException {
    Set<String> documented = new TreeSet<>();
    for (Map.Entry<String, JsonNode> path : openApi().get("paths").properties()) {
      if (ANONYMOUS.contains(path.getKey())
          || path.getKey().startsWith(PublicCatalogRoutes.GATEWAY + "/")) {
        continue;
      }
      for (Map.Entry<String, JsonNode> operation : path.getValue().properties()) {
        String method = operation.getKey().toUpperCase(Locale.ROOT);
        if (!Set.of("GET", "POST").contains(method)) {
          continue;
        }
        documented.add(method + " " + path.getKey());
        ExchangeRoutes.Route route =
            ExchangeRoutes.find(method, path.getKey())
                .orElseThrow(
                    () -> new AssertionError("no table entry for " + method + " " + path.getKey()));
        List<String> scopes = scopes(operation.getValue());
        if (scopes.size() == 1) {
          assertThat(route.capability())
              .as(method + " " + path.getKey())
              .isEqualTo(scopes.getFirst());
          assertThat(route.otherCapability()).as(method + " " + path.getKey()).isNull();
        } else if (route.otherCapability() != null) {
          assertThat(scopes)
              .as(method + " " + path.getKey())
              .containsExactly(route.capability(), route.otherCapability());
        } else {
          assertThat(route.capability())
              .as(method + " " + path.getKey())
              .isEqualTo(ExchangeRoutes.PER_KIND);
          assertThat(new TreeSet<>(scopes))
              .as(method + " " + path.getKey())
              .isEqualTo(new TreeSet<>(ExchangeRoutes.RESOLVE_KIND_SCOPES.values()));
        }
      }
    }
    Set<String> table = new TreeSet<>();
    for (ExchangeRoutes.Route route : ExchangeRoutes.ROUTES) {
      table.add(route.method().name() + " " + route.pattern().getPatternString());
    }
    assertThat(table).isEqualTo(documented);
  }

  @Test
  void thePublicTableMatchesTheDocumentAndEveryPublicRouteIsAnonymous() throws IOException {
    Set<String> documented = new TreeSet<>();
    for (Map.Entry<String, JsonNode> path : openApi().get("paths").properties()) {
      if (!path.getKey().startsWith(PublicCatalogRoutes.GATEWAY + "/")) {
        continue;
      }
      documented.add(path.getKey());
      assertThat(path.getValue().propertyNames()).as(path.getKey()).containsExactly("get");
      JsonNode operation = path.getValue().get("get");
      assertThat(operation.get("security").isArray() && operation.get("security").isEmpty())
          .as(path.getKey() + " declares security: []")
          .isTrue();
      assertThat(operation.toString()).as(path.getKey()).doesNotContain("DPoP");
    }
    assertThat(documented).isEqualTo(new TreeSet<>(PublicCatalogRoutes.ROUTES));
    assertThat(PublicCatalogRoutes.serves("GET", "/catalog/v1/public/items/v/7/1")).isTrue();
    assertThat(PublicCatalogRoutes.serves("HEAD", "/catalog/v1/public/manufacturers")).isTrue();
    assertThat(PublicCatalogRoutes.serves("GET", "/catalog/v1/public/blueprints")).isTrue();
    assertThat(PublicCatalogRoutes.serves("GET", "/catalog/v1/public/commodities/v/7/1")).isTrue();
    assertThat(PublicCatalogRoutes.serves("HEAD", "/catalog/v1/public/blueprint-pools")).isTrue();
    assertThat(PublicCatalogRoutes.serves("GET", "/catalog/v1/public/contracts")).isTrue();
    assertThat(PublicCatalogRoutes.serves("GET", "/catalog/v1/public/contract-scenarios/v/7/1"))
        .isTrue();
    assertThat(PublicCatalogRoutes.serves("HEAD", "/catalog/v1/public/factions")).isTrue();
    assertThat(PublicCatalogRoutes.serves("GET", "/catalog/v1/public/ships")).isTrue();
    assertThat(PublicCatalogRoutes.serves("GET", "/catalog/v1/public/loadouts/v/7/1")).isTrue();
    assertThat(PublicCatalogRoutes.serves("GET", "/catalog/v1/public/starmap")).isTrue();
    assertThat(PublicCatalogRoutes.serves("HEAD", "/catalog/v1/public/starmap/v/7/1")).isTrue();
    assertThat(PublicCatalogRoutes.serves("POST", "/catalog/v1/public/items")).isFalse();
    assertThat(PublicCatalogRoutes.serves("OPTIONS", "/catalog/v1/public/items")).isFalse();
    assertThat(PublicCatalogRoutes.serves("GET", "/catalog/v1/public/hangars")).isFalse();
    assertThat(PublicCatalogRoutes.serves("GET", "/catalog/v1/public/shops")).isFalse();
    assertThat(PublicCatalogRoutes.serves("GET", "/catalog/v1/public/shops/v/7/1")).isFalse();
    assertThat(PublicCatalogRoutes.serves("GET", "/catalog/v1/public/items/")).isFalse();
    assertThat(PublicCatalogRoutes.serves("GET", "/catalog/v1/public/items/v/7")).isFalse();
  }

  @Test
  void aCatalogueDomainsEntryAndPagesAreReadsUnderTheDomainsOwnScope() {
    Map<String, String> scopes =
        Map.ofEntries(
            Map.entry("manufacturers", "exchange.catalog.manufacturers.read"),
            Map.entry("items", "exchange.catalog.items.read"),
            Map.entry("blueprints", "exchange.catalog.blueprints.read"),
            Map.entry("commodities", "exchange.catalog.commodities.read"),
            Map.entry("blueprint-pools", "exchange.catalog.blueprints.read"),
            Map.entry("contracts", "exchange.catalog.contracts.read"),
            Map.entry("contract-scenarios", "exchange.catalog.contracts.read"),
            Map.entry("factions", "exchange.catalog.factions.read"),
            Map.entry("ships", "exchange.catalog.ships.read"),
            Map.entry("loadouts", "exchange.catalog.loadouts.read"),
            Map.entry("starmap", "exchange.catalog.starmap.read"),
            Map.entry("shops", "exchange.catalog.shops.read"));
    scopes.forEach((domain, scope) -> {
      for (String path :
          List.of("/exchange/v1/catalog/" + domain, "/exchange/v1/catalog/" + domain + "/v/7/1")) {
        ExchangeRoutes.Route route = ExchangeRoutes.find("GET", path).orElseThrow();
        assertThat(route.capability()).as(path).isEqualTo(scope);
        assertThat(route.write()).as(path).isFalse();
      }
    });
    assertThat(ExchangeRoutes.find("GET", "/exchange/v1/catalog/vehicles")).isEmpty();
    assertThat(ExchangeRoutes.find("GET", "/exchange/v1/catalog/manufacturers/v/7")).isEmpty();
    assertThat(ExchangeRoutes.find("GET", "/exchange/v1/catalog/items/v/7")).isEmpty();
    assertThat(ExchangeRoutes.find("POST", "/exchange/v1/catalog/manufacturers")).isEmpty();
    assertThat(ExchangeRoutes.find("POST", "/exchange/v1/catalog/items")).isEmpty();
    assertThat(ExchangeRoutes.find("GET", "/exchange/v1/catalog/blueprints/v/7")).isEmpty();
    assertThat(ExchangeRoutes.find("POST", "/exchange/v1/catalog/commodities")).isEmpty();
  }

  @Test
  void onlyTheCatalogueDomainsAreHeldToTheCatalogueLimitsAndOnlyTheirPagesCount() {
    Map<String, String> domains =
        Map.of(
            "/exchange/v1/catalog/manufacturers", "manufacturers",
            "/exchange/v1/catalog/manufacturers/v/7/1", "manufacturers",
            "/exchange/v1/catalog/items", "items",
            "/exchange/v1/catalog/items/v/7/1", "items");
    domains.forEach((path, domain) -> {
      ExchangeRoutes.Route route = ExchangeRoutes.find("GET", path).orElseThrow();
      assertThat(route.catalogDomain()).as(path).isEqualTo(domain);
      assertThat(route.catalogVersion(path))
          .as(path)
          .isEqualTo(path.endsWith("/v/7/1") ? "7" : null);
    });
    ExchangeRoutes.Route page =
        ExchangeRoutes.find("GET", "/exchange/v1/catalog/items/v/7/1").orElseThrow();
    assertThat(page.catalogVersion("/exchange/v1/catalog/items/v/07/1")).isNull();
    assertThat(ExchangeRoutes.find("POST", "/exchange/v1/catalog/resolve").orElseThrow())
        .extracting(ExchangeRoutes.Route::catalogDomain)
        .isNull();
    assertThat(ExchangeRoutes.find("GET", "/exchange/v1/catalog/locations").orElseThrow())
        .extracting(ExchangeRoutes.Route::catalogDomain)
        .isNull();
  }

  @Test
  void resolveAndLocationsNeedTheirDomainsScopeAndAloneTakePartInTheTransition() {
    ExchangeRoutes.Route resolve =
        ExchangeRoutes.find("POST", "/exchange/v1/catalog/resolve").orElseThrow();
    ExchangeRoutes.Route locations =
        ExchangeRoutes.find("GET", "/exchange/v1/catalog/locations").orElseThrow();

    assertThat(resolve.capability()).isEqualTo(ExchangeRoutes.PER_KIND);
    assertThat(locations.capability()).isEqualTo("exchange.catalog.starmap.read");
    assertThat(ExchangeRoutes.ROUTES.stream().filter(ExchangeRoutes.Route::scopeTransition))
        .containsExactlyInAnyOrder(resolve, locations);
    assertThat(ExchangeRoutes.RESOLVE_KIND_SCOPES)
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(
                "BLUEPRINT", "exchange.catalog.blueprints.read",
                "ITEM", "exchange.catalog.items.read",
                "MATERIAL", "exchange.catalog.commodities.read",
                "SHIP_TYPE", "exchange.catalog.ships.read"));
  }

  @Test
  void theResolveRouteAdmitsAnyKindsScopeAndNothingElse() {
    ExchangeRoutes.Route resolve =
        ExchangeRoutes.find("POST", "/exchange/v1/catalog/resolve").orElseThrow();

    ExchangeRoutes.RESOLVE_KIND_SCOPES
        .values()
        .forEach(scope -> assertThat(resolve.admits(Set.of(scope))).as(scope).isTrue());
    assertThat(resolve.admits(Set.of("exchange.connect", "exchange.catalog.starmap.read")))
        .isFalse();
    assertThat(resolve.admits(Set.of())).isFalse();
    assertThat(ExchangeRoutes.resolveScope("ITEM")).isEqualTo("exchange.catalog.items.read");
    assertThat(ExchangeRoutes.resolveScope("SPACESHIP")).isNull();
    assertThat(ExchangeRoutes.resolveScope(null)).isNull();
  }

  @Test
  void aShareCodeOpensWithEitherOfTwoScopes_andNoOtherRouteHasASecondOne() {
    ExchangeRoutes.Route open =
        ExchangeRoutes.find("POST", "/exchange/v1/share-codes/open").orElseThrow();

    assertThat(open.capability()).isEqualTo("exchange.loadouts.read");
    assertThat(open.otherCapability()).isEqualTo("exchange.traderoutes.plan");
    assertThat(open.admits(Set.of("exchange.loadouts.read"))).isTrue();
    assertThat(open.admits(Set.of("exchange.traderoutes.plan"))).isTrue();
    assertThat(open.admits(Set.of("exchange.connect", "exchange.loadouts.write"))).isFalse();
    assertThat(ExchangeRoutes.ROUTES.stream().filter(route -> route.otherCapability() != null))
        .containsExactly(open);
  }

  @Test
  void theChangeDraftBankRequestHomeLocationAndJobOrderRoutesAreTheWrites() {
    Set<String> writes = new TreeSet<>();
    for (ExchangeRoutes.Route route : ExchangeRoutes.ROUTES) {
      if (route.write()) {
        writes.add(route.pattern().getPatternString());
      }
    }
    assertThat(writes)
        .containsExactly(
            "/exchange/v1/bank/requests",
            "/exchange/v1/bank/requests/{id}/cancel",
            "/exchange/v1/bank/requests/{id}/correction",
            "/exchange/v1/job-orders",
            "/exchange/v1/job-orders/{id}/cancel",
            "/exchange/v1/job-orders/{id}/comment",
            "/exchange/v1/job-orders/{id}/target",
            "/exchange/v1/me/blueprints/changes",
            "/exchange/v1/me/drafts/blueprints",
            "/exchange/v1/me/drafts/refinery-orders",
            "/exchange/v1/me/loadouts/changes",
            "/exchange/v1/me/loadouts/take-over",
            "/exchange/v1/me/loadouts/{id}/notes/changes",
            "/exchange/v1/me/loadouts/{id}/share",
            "/exchange/v1/me/loadouts/{id}/share/end",
            "/exchange/v1/me/loaners/changes",
            "/exchange/v1/me/patch-change/home-location",
            "/exchange/v1/me/refinery-orders/changes",
            "/exchange/v1/me/ships/changes",
            "/exchange/v1/me/stock/changes",
            "/exchange/v1/org-stock/changes",
            "/exchange/v1/trade-routes/flight",
            "/exchange/v1/trade-routes/flight/abandon",
            "/exchange/v1/trade-routes/flight/finish",
            "/exchange/v1/trade-routes/flight/history/{id}/delete",
            "/exchange/v1/trade-routes/flight/loading-jobs/{id}",
            "/exchange/v1/trade-routes/flight/marks",
            "/exchange/v1/trade-routes/flight/position",
            "/exchange/v1/trade-routes/flight/redo",
            "/exchange/v1/trade-routes/flight/undo",
            "/exchange/v1/trade-routes/saved-routes",
            "/exchange/v1/trade-routes/saved-routes/{id}/content",
            "/exchange/v1/trade-routes/saved-routes/{id}/delete",
            "/exchange/v1/trade-routes/saved-routes/{id}/label",
            "/exchange/v1/trade-routes/stop-ratings/reports",
            "/exchange/v1/trade-routes/stop-ratings/reports/{id}/delete");
    assertThat(
            ExchangeRoutes.find("POST", "/exchange/v1/me/account-check")
                .orElseThrow()
                .accountCheck())
        .isTrue();
    assertThat(
            ExchangeRoutes.find("POST", "/exchange/v1/catalog/resolve")
                .orElseThrow()
                .accountCheck())
        .isFalse();
  }

  /**
   * Returns the scopes an operation's {@code memberToken} requirement lists.
   *
   * @param operation the operation
   * @return the scopes
   */
  private static List<String> scopes(JsonNode operation) {
    List<String> scopes = new ArrayList<>();
    for (JsonNode requirement : operation.path("security")) {
      for (JsonNode scope : requirement.path("memberToken")) {
        scopes.add(scope.stringValue());
      }
    }
    return scopes;
  }

  /**
   * Reads the committed OpenAPI document.
   *
   * @return its root
   * @throws IOException if it cannot be read
   */
  private JsonNode openApi() throws IOException {
    try (InputStream in = getClass().getResourceAsStream(OPENAPI)) {
      assertThat(in).isNotNull();
      return JsonMapper.builder().build().readTree(in);
    }
  }
}
