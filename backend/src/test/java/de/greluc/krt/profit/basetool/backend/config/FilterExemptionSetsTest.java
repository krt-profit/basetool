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

package de.greluc.krt.profit.basetool.backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.config.PathControlInventory.Endpoint;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ActingMemberFilter;
import de.greluc.krt.profit.basetool.backend.exchange.web.ExchangePublicCatalogSnapshotController;
import de.greluc.krt.profit.basetool.backend.identity.api.PendingApprovalAccessFilter;
import de.greluc.krt.profit.basetool.backend.identity.api.TermsAcceptanceGate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.context.WebApplicationContext;

/**
 * Pins the pending-approval, terms-acceptance and acting-member path sets to exact, literal paths
 * that name real mappings (REQ-SEC-080).
 */
@SpringBootTest
class FilterExemptionSetsTest {

  /** The pending-approval gate's exemptions. */
  private static final List<String> PENDING_EXEMPT =
      List.of("/api/v1/users/me/registration-status", "/api/v1/terms/document");

  /** The terms gate's exemptions. */
  private static final List<String> TERMS_EXEMPT =
      List.of(
          "/api/v1/terms/document",
          "/api/v1/terms/status",
          "/api/v1/terms/acceptance",
          "/api/v1/users/me/registration-status");

  /** The mappings under {@code /api/v1/terms} reviewed as gated by consent: the administration. */
  private static final List<String> TERMS_GATED =
      List.of("/api/v1/terms/admin", "/api/v1/terms/admin/pending-count");

  /**
   * The public catalogue below {@code /api/v1/exchange}, served only to the gateway's own identity
   * and never on behalf of a member, so none of it is an acting path (REQ-CATX-016).
   */
  private static final String GATEWAY_ONLY = ExchangePublicCatalogSnapshotController.PATH;

  /** The endpoints the ingest gateway may act on for a member. */
  private static final List<String> ACTING_PATHS =
      List.of(
          "/api/v1/exchange/bank/accounts",
          "/api/v1/exchange/bank/accounts/{id}/balance-series",
          "/api/v1/exchange/bank/accounts/{id}/bookings",
          "/api/v1/exchange/bank/queue",
          "/api/v1/exchange/bank/requests",
          "/api/v1/exchange/bank/requests/{id}/cancel",
          "/api/v1/exchange/bank/requests/{id}/correction",
          "/api/v1/exchange/catalog/domains/blueprints",
          "/api/v1/exchange/catalog/domains/blueprints/v/{version}/{page}",
          "/api/v1/exchange/catalog/domains/commodities",
          "/api/v1/exchange/catalog/domains/commodities/v/{version}/{page}",
          "/api/v1/exchange/catalog/domains/blueprint-pools",
          "/api/v1/exchange/catalog/domains/blueprint-pools/v/{version}/{page}",
          "/api/v1/exchange/catalog/domains/contracts",
          "/api/v1/exchange/catalog/domains/contracts/v/{version}/{page}",
          "/api/v1/exchange/catalog/domains/contract-scenarios",
          "/api/v1/exchange/catalog/domains/contract-scenarios/v/{version}/{page}",
          "/api/v1/exchange/catalog/domains/factions",
          "/api/v1/exchange/catalog/domains/factions/v/{version}/{page}",
          "/api/v1/exchange/catalog/domains/items",
          "/api/v1/exchange/catalog/domains/items/v/{version}/{page}",
          "/api/v1/exchange/catalog/domains/manufacturers",
          "/api/v1/exchange/catalog/domains/manufacturers/v/{version}/{page}",
          "/api/v1/exchange/catalog/domains/ships",
          "/api/v1/exchange/catalog/domains/ships/v/{version}/{page}",
          "/api/v1/exchange/catalog/domains/loadouts",
          "/api/v1/exchange/catalog/domains/loadouts/v/{version}/{page}",
          "/api/v1/exchange/catalog/domains/starmap",
          "/api/v1/exchange/catalog/domains/starmap/v/{version}/{page}",
          "/api/v1/exchange/catalog/domains/shops",
          "/api/v1/exchange/catalog/domains/shops/v/{version}/{page}",
          "/api/v1/exchange/catalog/locations",
          "/api/v1/exchange/catalog/resolve",
          "/api/v1/exchange/job-orders",
          "/api/v1/exchange/job-orders/create-options",
          "/api/v1/exchange/job-orders/{id}/cancel",
          "/api/v1/exchange/job-orders/{id}/target",
          "/api/v1/exchange/job-orders/{id}/comment",
          "/api/v1/exchange/loaner-matrix",
          "/api/v1/exchange/me/account-check",
          "/api/v1/exchange/me/blueprints",
          "/api/v1/exchange/me/blueprints/changes",
          "/api/v1/exchange/me/drafts/blueprints",
          "/api/v1/exchange/me/drafts/refinery-orders",
          "/api/v1/exchange/me/installation",
          "/api/v1/exchange/me/loadouts",
          "/api/v1/exchange/me/loadouts/changes",
          "/api/v1/exchange/me/loadouts/{id}/notes",
          "/api/v1/exchange/me/loadouts/{id}/notes/changes",
          "/api/v1/exchange/me/loadouts/{id}/resolved",
          "/api/v1/exchange/me/loadouts/{id}/share",
          "/api/v1/exchange/me/loadouts/{id}/share/end",
          "/api/v1/exchange/me/loadouts/take-over",
          "/api/v1/exchange/share-codes/open",
          "/api/v1/exchange/me/loaners",
          "/api/v1/exchange/me/loaners/changes",
          "/api/v1/exchange/me/org-demand",
          "/api/v1/exchange/me/org-units",
          "/api/v1/exchange/me/patch-change",
          "/api/v1/exchange/me/patch-change/home-location",
          "/api/v1/exchange/me/refinery-orders",
          "/api/v1/exchange/me/refinery-orders/changes",
          "/api/v1/exchange/me/ships",
          "/api/v1/exchange/me/ships/changes",
          "/api/v1/exchange/me/stock",
          "/api/v1/exchange/me/stock/changes",
          "/api/v1/exchange/me/store-choices/job-orders",
          "/api/v1/exchange/me/store-choices/receivers",
          "/api/v1/exchange/org-stock",
          "/api/v1/exchange/org-stock/changes",
          "/api/v1/exchange/org-stock/members",
          "/api/v1/exchange/org-stock/targets",
          "/api/v1/exchange/trade-routes/catalog",
          "/api/v1/exchange/trade-routes/settings",
          "/api/v1/exchange/trade-routes/jobs/search",
          "/api/v1/exchange/trade-routes/jobs/{id}",
          "/api/v1/exchange/trade-routes/jobs/{id}/stop",
          "/api/v1/exchange/trade-routes/flight",
          "/api/v1/exchange/trade-routes/flight/history",
          "/api/v1/exchange/trade-routes/flight/position",
          "/api/v1/exchange/trade-routes/flight/loading-jobs/{id}",
          "/api/v1/exchange/trade-routes/flight/marks",
          "/api/v1/exchange/trade-routes/flight/undo",
          "/api/v1/exchange/trade-routes/flight/redo",
          "/api/v1/exchange/trade-routes/flight/finish",
          "/api/v1/exchange/trade-routes/flight/abandon",
          "/api/v1/exchange/trade-routes/flight/history/{id}/delete",
          "/api/v1/exchange/trade-routes/saved-routes",
          "/api/v1/exchange/trade-routes/saved-routes/{id}",
          "/api/v1/exchange/trade-routes/saved-routes/{id}/label",
          "/api/v1/exchange/trade-routes/saved-routes/{id}/content",
          "/api/v1/exchange/trade-routes/saved-routes/{id}/delete",
          "/api/v1/exchange/trade-routes/jobs/open-saved",
          "/api/v1/exchange/trade-routes/jobs/open-shared",
          "/api/v1/exchange/trade-routes/jobs/replan",
          "/api/v1/exchange/trade-routes/jobs/optimise",
          "/api/v1/exchange/trade-routes/jobs/candidates",
          "/api/v1/exchange/trade-routes/jobs/alternatives",
          "/api/v1/exchange/trade-routes/stop-ratings",
          "/api/v1/exchange/trade-routes/stop-ratings/mine",
          "/api/v1/exchange/trade-routes/stop-ratings/reports",
          "/api/v1/exchange/trade-routes/stop-ratings/reports/{id}/delete");

  @Autowired private WebApplicationContext context;

  @Test
  @DisplayName("the pending-approval gate exempts exactly its two paths")
  void pendingExemptionsAreExact() {
    List<String> actual = new ArrayList<>(PendingApprovalAccessFilter.ANONYMOUS_READ_PATHS);
    actual.add(PendingApprovalAccessFilter.SELF_STATUS_PATH);

    assertThat(actual).containsExactlyInAnyOrderElementsOf(PENDING_EXEMPT);
  }

  @Test
  @DisplayName("the terms gate exempts exactly its four paths")
  void termsExemptionsAreExact() {
    assertThat(TermsAcceptanceGate.EXEMPT_PATHS).containsExactlyInAnyOrderElementsOf(TERMS_EXEMPT);
  }

  @Test
  @DisplayName("the acting-member filter acts on exactly its twenty-five paths")
  void actingPathsAreExact() {
    assertThat(ActingMemberFilter.ACTING_PATHS).containsExactlyInAnyOrderElementsOf(ACTING_PATHS);
  }

  @Test
  @DisplayName("every exempt path is literal or whole-segment variables and names a real mapping")
  void everyExemptPathIsALiteralRealMapping() {
    List<String> all =
        Stream.of(PENDING_EXEMPT, TERMS_EXEMPT, ACTING_PATHS).flatMap(List::stream).toList();

    assertThat(all)
        .noneMatch(
            path -> path.contains("*") || path.replaceAll("/\\{[a-z]+}(?=/|$)", "/").contains("{"));
    assertThat(PathControlInventory.unmappedPaths(all, PathControlInventory.dispatcher(context)))
        .isEmpty();
  }

  @Test
  @DisplayName("every mapping under /api/v1/terms is exempt from the terms gate, or decided")
  void everyTermsMappingIsListed() {
    List<Endpoint> endpoints = PathControlInventory.dispatcher(context);

    assertThat(endpoints)
        .filteredOn(e -> PathControlInventory.isUnder(e.pattern(), "/api/v1/terms"))
        .hasSizeGreaterThanOrEqualTo(3);
    List<String> decided = new ArrayList<>(TERMS_EXEMPT);
    decided.addAll(TERMS_GATED);
    assertThat(PathControlInventory.unlistedBelow("/api/v1/terms", decided, endpoints))
        .as(
            "a new /api/v1/terms mapping is gated by consent unless TermsAcceptanceGate"
                + " lists it; decide which, and list it in TERMS_EXEMPT or TERMS_GATED")
        .isEmpty();
  }

  @Test
  @DisplayName("every exchange mapping is an acting path, the gateway-only public catalogue aside")
  void everyExchangeMappingIsAnActingPath() {
    List<Endpoint> endpoints = PathControlInventory.dispatcher(context);
    List<Endpoint> memberRoutes =
        endpoints.stream()
            .filter(e -> !PathControlInventory.isUnder(e.pattern(), GATEWAY_ONLY))
            .toList();

    assertThat(PathControlInventory.unlistedBelow("/api/v1/exchange", ACTING_PATHS, memberRoutes))
        .isEmpty();
    assertThat(endpoints)
        .filteredOn(e -> PathControlInventory.isUnder(e.pattern(), GATEWAY_ONLY))
        .as("the gateway-only public catalogue is mapped")
        .isNotEmpty();
    assertThat(ActingMemberFilter.ACTING_PATHS)
        .as("no member is ever acted for on the gateway-only public catalogue")
        .noneMatch(path -> PathControlInventory.isUnder(path, GATEWAY_ONLY));
  }
}
