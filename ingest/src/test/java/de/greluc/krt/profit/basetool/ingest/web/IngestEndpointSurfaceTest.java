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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes;
import de.greluc.krt.profit.basetool.ingest.contract.PublicCatalogRoutes;
import de.greluc.krt.profit.basetool.ingest.edge.IngestPathScope;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffStagingService;
import de.greluc.krt.profit.basetool.testsupport.web.Call;
import de.greluc.krt.profit.basetool.testsupport.web.EndpointEnumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.context.WebApplicationContext;

/**
 * Pins the gateway's routed surface to exactly the exchange routes and the public catalogue
 * (REQ-INGEST-001, REQ-XCH-001, REQ-CATX-016), since the protective filters scope themselves to
 * {@code /exchange/**} via {@link IngestPathScope}. Uses {@link EndpointEnumeration}; only Boot's
 * {@code /error} is tolerated besides.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class IngestEndpointSurfaceTest {

  /** The complete routed gateway surface (REQ-INGEST-001). */
  private static final Set<Call> INGEST_SURFACE =
      Set.of(
          new Call(HttpMethod.GET, "/exchange/v1/openapi.json"),
          new Call(HttpMethod.GET, "/exchange/v1/schemas/x"),
          new Call(HttpMethod.GET, "/exchange/v1"),
          new Call(HttpMethod.POST, "/exchange/v1/me/installation"),
          new Call(HttpMethod.POST, "/exchange/v1/me/account-check"),
          new Call(HttpMethod.POST, "/exchange/v1/catalog/resolve"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/locations"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/manufacturers"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/manufacturers/v/x/x"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/items"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/items/v/x/x"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/blueprints"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/blueprints/v/x/x"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/commodities"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/commodities/v/x/x"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/blueprint-pools"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/blueprint-pools/v/x/x"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/contracts"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/contracts/v/x/x"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/contract-scenarios"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/contract-scenarios/v/x/x"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/factions"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/factions/v/x/x"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/ships"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/ships/v/x/x"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/loadouts"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/loadouts/v/x/x"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/starmap"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/starmap/v/x/x"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/shops"),
          new Call(HttpMethod.GET, "/exchange/v1/catalog/shops/v/x/x"),
          new Call(HttpMethod.GET, "/exchange/v1/loaner-matrix"),
          new Call(HttpMethod.GET, "/exchange/v1/me/blueprints"),
          new Call(HttpMethod.GET, "/exchange/v1/me/stock"),
          new Call(HttpMethod.GET, "/exchange/v1/me/ships"),
          new Call(HttpMethod.GET, "/exchange/v1/me/loaners"),
          new Call(HttpMethod.GET, "/exchange/v1/me/loadouts"),
          new Call(
              HttpMethod.GET,
              "/exchange/v1/me/loadouts/00000000-0000-4000-8000-000000000000/resolved"),
          new Call(HttpMethod.GET, "/exchange/v1/me/refinery-orders"),
          new Call(HttpMethod.GET, "/exchange/v1/me/org-demand"),
          new Call(HttpMethod.GET, "/exchange/v1/me/org-units"),
          new Call(HttpMethod.GET, "/exchange/v1/me/patch-change"),
          new Call(HttpMethod.GET, "/exchange/v1/org-stock"),
          new Call(HttpMethod.GET, "/exchange/v1/org-stock/members"),
          new Call(HttpMethod.GET, "/exchange/v1/me/store-choices/receivers"),
          new Call(HttpMethod.GET, "/exchange/v1/me/store-choices/job-orders"),
          new Call(HttpMethod.GET, "/exchange/v1/org-stock/targets"),
          new Call(HttpMethod.GET, "/exchange/v1/bank/accounts"),
          new Call(
              HttpMethod.GET,
              "/exchange/v1/bank/accounts/00000000-0000-4000-8000-000000000000/bookings"),
          new Call(
              HttpMethod.GET,
              "/exchange/v1/bank/accounts/00000000-0000-4000-8000-000000000000/balance-series"),
          new Call(HttpMethod.GET, "/exchange/v1/bank/queue"),
          new Call(HttpMethod.GET, "/exchange/v1/bank/requests"),
          new Call(HttpMethod.POST, "/exchange/v1/bank/requests"),
          new Call(
              HttpMethod.POST,
              "/exchange/v1/bank/requests/00000000-0000-4000-8000-000000000000/correction"),
          new Call(
              HttpMethod.POST,
              "/exchange/v1/bank/requests/00000000-0000-4000-8000-000000000000/cancel"),
          new Call(HttpMethod.GET, "/exchange/v1/job-orders"),
          new Call(HttpMethod.GET, "/exchange/v1/job-orders/create-options"),
          new Call(HttpMethod.POST, "/exchange/v1/job-orders"),
          new Call(
              HttpMethod.POST,
              "/exchange/v1/job-orders/00000000-0000-4000-8000-000000000000/cancel"),
          new Call(
              HttpMethod.POST,
              "/exchange/v1/job-orders/00000000-0000-4000-8000-000000000000/target"),
          new Call(
              HttpMethod.POST,
              "/exchange/v1/job-orders/00000000-0000-4000-8000-000000000000/comment"),
          new Call(HttpMethod.POST, "/exchange/v1/org-stock/changes"),
          new Call(HttpMethod.POST, "/exchange/v1/me/blueprints/changes"),
          new Call(HttpMethod.POST, "/exchange/v1/me/stock/changes"),
          new Call(HttpMethod.POST, "/exchange/v1/me/ships/changes"),
          new Call(HttpMethod.POST, "/exchange/v1/me/loaners/changes"),
          new Call(HttpMethod.POST, "/exchange/v1/me/loadouts/changes"),
          new Call(
              HttpMethod.GET,
              "/exchange/v1/me/loadouts/00000000-0000-4000-8000-000000000000/notes"),
          new Call(
              HttpMethod.POST,
              "/exchange/v1/me/loadouts/00000000-0000-4000-8000-000000000000/notes/changes"),
          new Call(
              HttpMethod.POST,
              "/exchange/v1/me/loadouts/00000000-0000-4000-8000-000000000000/share"),
          new Call(
              HttpMethod.POST,
              "/exchange/v1/me/loadouts/00000000-0000-4000-8000-000000000000/share/end"),
          new Call(HttpMethod.POST, "/exchange/v1/me/loadouts/take-over"),
          new Call(HttpMethod.POST, "/exchange/v1/share-codes/open"),
          new Call(HttpMethod.POST, "/exchange/v1/me/refinery-orders/changes"),
          new Call(HttpMethod.POST, "/exchange/v1/me/patch-change/home-location"),
          new Call(HttpMethod.POST, "/exchange/v1/me/drafts/blueprints"),
          new Call(HttpMethod.POST, "/exchange/v1/me/drafts/refinery-orders"),
          new Call(HttpMethod.GET, "/exchange/v1/trade-routes/catalog"),
          new Call(HttpMethod.GET, "/exchange/v1/trade-routes/settings"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/jobs/search"),
          new Call(
              HttpMethod.GET,
              "/exchange/v1/trade-routes/jobs/00000000-0000-4000-8000-000000000000"),
          new Call(
              HttpMethod.POST,
              "/exchange/v1/trade-routes/jobs/00000000-0000-4000-8000-000000000000/stop"),
          new Call(HttpMethod.GET, "/exchange/v1/trade-routes/flight"),
          new Call(HttpMethod.GET, "/exchange/v1/trade-routes/flight/history"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/flight"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/flight/position"),
          new Call(
              HttpMethod.POST,
              "/exchange/v1/trade-routes/flight/loading-jobs/00000000-0000-4000-8000-000000000000"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/flight/marks"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/flight/undo"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/flight/redo"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/flight/finish"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/flight/abandon"),
          new Call(
              HttpMethod.POST,
              "/exchange/v1/trade-routes/flight/history/00000000-0000-4000-8000-000000000000/delete"),
          new Call(HttpMethod.GET, "/exchange/v1/trade-routes/saved-routes"),
          new Call(
              HttpMethod.GET,
              "/exchange/v1/trade-routes/saved-routes/00000000-0000-4000-8000-000000000000"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/saved-routes"),
          new Call(
              HttpMethod.POST,
              "/exchange/v1/trade-routes/saved-routes/00000000-0000-4000-8000-000000000000/label"),
          new Call(
              HttpMethod.POST,
              "/exchange/v1/trade-routes/saved-routes/00000000-0000-4000-8000-000000000000/content"),
          new Call(
              HttpMethod.POST,
              "/exchange/v1/trade-routes/saved-routes/00000000-0000-4000-8000-000000000000/delete"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/jobs/open-saved"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/jobs/open-shared"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/jobs/replan"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/jobs/optimise"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/jobs/candidates"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/jobs/alternatives"),
          new Call(HttpMethod.GET, "/exchange/v1/trade-routes/stop-ratings"),
          new Call(HttpMethod.GET, "/exchange/v1/trade-routes/stop-ratings/mine"),
          new Call(HttpMethod.POST, "/exchange/v1/trade-routes/stop-ratings/reports"),
          new Call(
              HttpMethod.POST,
              "/exchange/v1/trade-routes/stop-ratings/reports/00000000-0000-4000-8000-000000000000/delete"));

  /** The anonymous public catalogue, behind its own filter chain and switch (REQ-CATX-016). */
  private static final Set<Call> PUBLIC_SURFACE =
      Set.of(
          new Call(HttpMethod.GET, "/catalog/v1/public/manufacturers"),
          new Call(HttpMethod.GET, "/catalog/v1/public/manufacturers/v/x/x"),
          new Call(HttpMethod.GET, "/catalog/v1/public/items"),
          new Call(HttpMethod.GET, "/catalog/v1/public/items/v/x/x"),
          new Call(HttpMethod.GET, "/catalog/v1/public/blueprints"),
          new Call(HttpMethod.GET, "/catalog/v1/public/blueprints/v/x/x"),
          new Call(HttpMethod.GET, "/catalog/v1/public/commodities"),
          new Call(HttpMethod.GET, "/catalog/v1/public/commodities/v/x/x"),
          new Call(HttpMethod.GET, "/catalog/v1/public/blueprint-pools"),
          new Call(HttpMethod.GET, "/catalog/v1/public/blueprint-pools/v/x/x"),
          new Call(HttpMethod.GET, "/catalog/v1/public/contracts"),
          new Call(HttpMethod.GET, "/catalog/v1/public/contracts/v/x/x"),
          new Call(HttpMethod.GET, "/catalog/v1/public/contract-scenarios"),
          new Call(HttpMethod.GET, "/catalog/v1/public/contract-scenarios/v/x/x"),
          new Call(HttpMethod.GET, "/catalog/v1/public/factions"),
          new Call(HttpMethod.GET, "/catalog/v1/public/factions/v/x/x"),
          new Call(HttpMethod.GET, "/catalog/v1/public/ships"),
          new Call(HttpMethod.GET, "/catalog/v1/public/ships/v/x/x"),
          new Call(HttpMethod.GET, "/catalog/v1/public/loadouts"),
          new Call(HttpMethod.GET, "/catalog/v1/public/loadouts/v/x/x"),
          new Call(HttpMethod.GET, "/catalog/v1/public/starmap"),
          new Call(HttpMethod.GET, "/catalog/v1/public/starmap/v/x/x"));

  /**
   * Boot's {@code BasicErrorController}: the target of the container's error dispatch, not an
   * application endpoint. Whether the dispatcher lists it depends on which auto-configurations the
   * shared test context happened to start first, so it is tolerated rather than required.
   */
  private static final String ERROR_PATH = "/error";

  @Autowired private WebApplicationContext context;

  @MockitoBean private JwtDecoder jwtDecoder;
  @MockitoBean private HandoffStagingService handoffStagingService;

  @Test
  void theDispatcherRoutesExactlyTheGatewaySurface() {
    List<Call> routed =
        EndpointEnumeration.mappings(context).stream()
            .filter(call -> !call.path().equals(ERROR_PATH))
            .toList();

    Set<Call> surface = new HashSet<>(INGEST_SURFACE);
    surface.addAll(PUBLIC_SURFACE);
    assertThat(routed)
        .as(
            "every endpoint outside /exchange and the public catalogue is served WITHOUT the"
                + " payload cap, rate limit and access log — add it there or extend"
                + " IngestPathScope first")
        .containsExactlyInAnyOrderElementsOf(surface);
  }

  @Test
  void everyRoutedPublicEndpointIsAPublicCatalogueRouteAndNoExchangeRoute() {
    for (Call call : PUBLIC_SURFACE) {
      assertThat(PublicCatalogRoutes.serves(call.method().name(), call.path()))
          .as("%s must be in the public route table", call)
          .isTrue();
      MockHttpServletRequest request =
          new MockHttpServletRequest(call.method().name(), call.path());
      request.setRequestURI(call.path());
      assertThat(IngestPathScope.isExchangeRequest(request)).as("%s", call).isFalse();
    }
  }

  @Test
  void everyRoutedIngestEndpointIsInsideTheProtectiveFilterScope() {
    for (Call call : INGEST_SURFACE) {
      MockHttpServletRequest request =
          new MockHttpServletRequest(call.method().name(), call.path());
      request.setRequestURI(call.path());

      assertThat(IngestPathScope.isExchangeRequest(request))
          .as("%s must be covered by the protective filters", call)
          .isTrue();
    }
  }

  @Test
  void everyServedExchangeRouteIsInTheGatedRouteTable() {
    for (Call call : EndpointEnumeration.mappings(context)) {
      if (!EndpointEnumeration.isUnder(call.path(), "/exchange")
          || call.path().equals("/exchange/v1/openapi.json")
          || call.path().startsWith("/exchange/v1/schemas/")) {
        continue;
      }
      assertThat(ExchangeRoutes.find(call.method().name(), call.path()))
          .as("%s is served but not in ExchangeRoutes, so the gate would answer 404", call)
          .isPresent();
    }
  }

  @Test
  void theRemovedExtractorRoutesAreNotRouted() {
    assertThat(EndpointEnumeration.mappings(context))
        .noneMatch(call -> EndpointEnumeration.isUnder(call.path(), "/v1"));
  }

  @Test
  void theGatewayServesNoGeneratedApiDocument() {
    assertThat(EndpointEnumeration.mappings(context))
        .noneMatch(call -> EndpointEnumeration.isUnder(call.path(), "/v3/api-docs"));
  }

  @Test
  void theEnumerationIsNotVacuous() {
    assertThat(EndpointEnumeration.patterns(context, HttpMethod.POST))
        .contains("/exchange/v1/me/drafts/refinery-orders", "/exchange/v1/me/drafts/blueprints");
    assertThat(EndpointEnumeration.patterns(context, HttpMethod.GET))
        .contains("/exchange/v1/openapi.json", "/exchange/v1/schemas/{name}");
  }
}
