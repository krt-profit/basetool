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

package de.greluc.krt.profit.basetool.testsupport.exchange;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The identifiers the ingest gateway, the backend and the frontend share on the frozen exchange
 * relay seam (REQ-XCH-037, D-05).
 *
 * <p>Each module's parity test asserts its own declarations against these values, so a rename on
 * one side alone fails that side's build. A deliberate change of the seam edits this class and
 * every side in one pull request.
 */
public final class ExchangeSeam {

  /** The path prefix of the exchange on the ingest gateway. */
  public static final String GATEWAY_PREFIX = "/exchange/v1";

  /** The path prefix of the backend surface the gateway relays to. */
  public static final String RELAY_PREFIX = "/api/v1/exchange";

  /** The root of the bank route family below either prefix, which the bank switch gates. */
  public static final String BANK_PATH = "/bank";

  /**
   * The root of the job-order route family below either prefix, which the job-order family switch
   * gates and, for its {@code POST}s, the job-order writes switch.
   */
  public static final String JOB_ORDERS_PATH = "/job-orders";

  /**
   * The root of the trade-route family below either prefix, which closes with the route tool's
   * switch.
   */
  public static final String TRADE_ROUTES_PATH = "/trade-routes";

  /**
   * The seconds a client waits after the {@code 503} of an area switch: {@code
   * BANK_EXCHANGE_DISABLED}, {@code JOB_ORDER_EXCHANGE_DISABLED} or {@code
   * JOB_ORDER_WRITES_DISABLED}.
   */
  public static final int AREA_SWITCH_RETRY_AFTER_SECONDS = 300;

  /**
   * Stands for the capability of a route that needs the read scope of the catalogue domain its
   * request's {@code kind} resolves, as {@link #RESOLVE_KIND_SCOPES} lists it (REQ-CATX-028).
   */
  public static final String PER_KIND_CAPABILITY = "kind";

  /** The read scope each {@code catalog/resolve} kind needs on both sides (REQ-CATX-028). */
  public static final @Unmodifiable Map<String, String> RESOLVE_KIND_SCOPES =
      Map.of(
          "BLUEPRINT", "exchange.catalog.blueprints.read",
          "ITEM", "exchange.catalog.items.read",
          "MATERIAL", "exchange.catalog.commodities.read",
          "SHIP_TYPE", "exchange.catalog.ships.read");

  /**
   * The gateway routes below {@link #GATEWAY_PREFIX} that, until the end of the catalogue scope
   * transition, also admit a client holding any other usable capability (REQ-CATX-028).
   */
  public static final @Unmodifiable Set<String> SCOPE_TRANSITION_PATHS =
      Set.of("/catalog/resolve", "/catalog/locations");

  /** The property both sides read the end of the catalogue scope transition from. */
  public static final String SCOPE_TRANSITION_END_PROPERTY = "app.exchange.scope-transition.end";

  /** The base capability every client holds. */
  public static final String CONNECT = "exchange.connect";

  /**
   * The 87 relay operations on 83 backend paths, each with the gateway route that relays it, the
   * capability both sides demand and the published schemas of its body and answer.
   */
  public static final @Unmodifiable List<RelayOperation> OPERATIONS =
      List.of(
          new RelayOperation(
              "GET",
              "",
              "/me/installation",
              CONNECT,
              false,
              null,
              "service-document.schema.json#/properties/installationId",
              "installationId"),
          new RelayOperation(
              "POST",
              "/me/installation",
              "/me/installation",
              CONNECT,
              false,
              "installation.schema.json",
              "installation.schema.json"),
          new RelayOperation(
              "POST",
              "/me/account-check",
              "/me/account-check",
              CONNECT,
              false,
              "account-check-request.schema.json",
              "account-check-response.schema.json"),
          new RelayOperation(
              "POST",
              "/catalog/resolve",
              "/catalog/resolve",
              PER_KIND_CAPABILITY,
              false,
              "resolve-request.schema.json",
              "resolve-response.schema.json"),
          new RelayOperation(
              "GET",
              "/catalog/locations",
              "/catalog/locations",
              "exchange.catalog.starmap.read",
              false,
              null,
              "location-list.schema.json"),
          new RelayOperation(
              "GET",
              "/catalog/manufacturers",
              "/catalog/domains/manufacturers",
              "exchange.catalog.manufacturers.read",
              false,
              null,
              "catalog-entry.schema.json#/$defs/member"),
          new RelayOperation(
              "GET",
              "/catalog/manufacturers/v/{version}/{page}",
              "/catalog/domains/manufacturers/v/{version}/{page}",
              "exchange.catalog.manufacturers.read",
              false,
              null,
              "catalog-page.schema.json#/$defs/manufacturersPage"),
          new RelayOperation(
              "GET",
              "/catalog/items",
              "/catalog/domains/items",
              "exchange.catalog.items.read",
              false,
              null,
              "catalog-entry.schema.json#/$defs/member"),
          new RelayOperation(
              "GET",
              "/catalog/items/v/{version}/{page}",
              "/catalog/domains/items/v/{version}/{page}",
              "exchange.catalog.items.read",
              false,
              null,
              "catalog-page.schema.json#/$defs/itemsPage"),
          new RelayOperation(
              "GET",
              "/catalog/blueprints",
              "/catalog/domains/blueprints",
              "exchange.catalog.blueprints.read",
              false,
              null,
              "catalog-entry.schema.json"),
          new RelayOperation(
              "GET",
              "/catalog/blueprints/v/{version}/{page}",
              "/catalog/domains/blueprints/v/{version}/{page}",
              "exchange.catalog.blueprints.read",
              false,
              null,
              "catalog-page.schema.json#/$defs/blueprintsPage"),
          new RelayOperation(
              "GET",
              "/catalog/commodities",
              "/catalog/domains/commodities",
              "exchange.catalog.commodities.read",
              false,
              null,
              "catalog-entry.schema.json"),
          new RelayOperation(
              "GET",
              "/catalog/commodities/v/{version}/{page}",
              "/catalog/domains/commodities/v/{version}/{page}",
              "exchange.catalog.commodities.read",
              false,
              null,
              "catalog-page.schema.json#/$defs/commoditiesPage"),
          new RelayOperation(
              "GET",
              "/catalog/blueprint-pools",
              "/catalog/domains/blueprint-pools",
              "exchange.catalog.blueprints.read",
              false,
              null,
              "catalog-entry.schema.json"),
          new RelayOperation(
              "GET",
              "/catalog/blueprint-pools/v/{version}/{page}",
              "/catalog/domains/blueprint-pools/v/{version}/{page}",
              "exchange.catalog.blueprints.read",
              false,
              null,
              "catalog-page.schema.json#/$defs/blueprintPoolsPage"),
          new RelayOperation(
              "GET",
              "/catalog/contracts",
              "/catalog/domains/contracts",
              "exchange.catalog.contracts.read",
              false,
              null,
              "catalog-entry.schema.json"),
          new RelayOperation(
              "GET",
              "/catalog/contracts/v/{version}/{page}",
              "/catalog/domains/contracts/v/{version}/{page}",
              "exchange.catalog.contracts.read",
              false,
              null,
              "catalog-page.schema.json#/$defs/contractsPage"),
          new RelayOperation(
              "GET",
              "/catalog/contract-scenarios",
              "/catalog/domains/contract-scenarios",
              "exchange.catalog.contracts.read",
              false,
              null,
              "catalog-entry.schema.json"),
          new RelayOperation(
              "GET",
              "/catalog/contract-scenarios/v/{version}/{page}",
              "/catalog/domains/contract-scenarios/v/{version}/{page}",
              "exchange.catalog.contracts.read",
              false,
              null,
              "catalog-page.schema.json#/$defs/contractScenariosPage"),
          new RelayOperation(
              "GET",
              "/catalog/factions",
              "/catalog/domains/factions",
              "exchange.catalog.factions.read",
              false,
              null,
              "catalog-entry.schema.json"),
          new RelayOperation(
              "GET",
              "/catalog/factions/v/{version}/{page}",
              "/catalog/domains/factions/v/{version}/{page}",
              "exchange.catalog.factions.read",
              false,
              null,
              "catalog-page.schema.json#/$defs/factionsPage"),
          new RelayOperation(
              "GET",
              "/catalog/ships",
              "/catalog/domains/ships",
              "exchange.catalog.ships.read",
              false,
              null,
              "catalog-entry.schema.json"),
          new RelayOperation(
              "GET",
              "/catalog/ships/v/{version}/{page}",
              "/catalog/domains/ships/v/{version}/{page}",
              "exchange.catalog.ships.read",
              false,
              null,
              "catalog-page.schema.json#/$defs/shipsPage"),
          new RelayOperation(
              "GET",
              "/catalog/loadouts",
              "/catalog/domains/loadouts",
              "exchange.catalog.loadouts.read",
              false,
              null,
              "catalog-entry.schema.json"),
          new RelayOperation(
              "GET",
              "/catalog/loadouts/v/{version}/{page}",
              "/catalog/domains/loadouts/v/{version}/{page}",
              "exchange.catalog.loadouts.read",
              false,
              null,
              "catalog-page.schema.json#/$defs/loadoutsPage"),
          new RelayOperation(
              "GET",
              "/catalog/starmap",
              "/catalog/domains/starmap",
              "exchange.catalog.starmap.read",
              false,
              null,
              "catalog-entry.schema.json"),
          new RelayOperation(
              "GET",
              "/catalog/starmap/v/{version}/{page}",
              "/catalog/domains/starmap/v/{version}/{page}",
              "exchange.catalog.starmap.read",
              false,
              null,
              "catalog-page.schema.json#/$defs/starmapPage"),
          new RelayOperation(
              "GET",
              "/catalog/shops",
              "/catalog/domains/shops",
              "exchange.catalog.shops.read",
              false,
              null,
              "catalog-entry.schema.json"),
          new RelayOperation(
              "GET",
              "/catalog/shops/v/{version}/{page}",
              "/catalog/domains/shops/v/{version}/{page}",
              "exchange.catalog.shops.read",
              false,
              null,
              "catalog-page.schema.json#/$defs/shopsPage"),
          new RelayOperation(
              "GET",
              "/loaner-matrix",
              "/loaner-matrix",
              "exchange.hangar.read",
              false,
              null,
              "loaner-matrix.schema.json"),
          new RelayOperation(
              "GET",
              "/me/blueprints",
              "/me/blueprints",
              "exchange.blueprints.read",
              true,
              null,
              "page.schema.json#/$defs/blueprintPage"),
          new RelayOperation(
              "POST",
              "/me/blueprints/changes",
              "/me/blueprints/changes",
              "exchange.blueprints.write",
              false,
              "change-set.schema.json#/$defs/blueprintChangeSet",
              "change-result.schema.json"),
          new RelayOperation(
              "GET",
              "/me/stock",
              "/me/stock",
              "exchange.stock.read",
              true,
              null,
              "page.schema.json#/$defs/stockPage"),
          new RelayOperation(
              "POST",
              "/me/stock/changes",
              "/me/stock/changes",
              "exchange.stock.write",
              false,
              "change-set.schema.json#/$defs/stockChangeSet",
              "change-result.schema.json"),
          new RelayOperation(
              "GET",
              "/me/ships",
              "/me/ships",
              "exchange.hangar.read",
              true,
              null,
              "page.schema.json#/$defs/shipPage"),
          new RelayOperation(
              "POST",
              "/me/ships/changes",
              "/me/ships/changes",
              "exchange.hangar.write",
              false,
              "change-set.schema.json#/$defs/shipChangeSet",
              "change-result.schema.json"),
          new RelayOperation(
              "GET",
              "/me/loaners",
              "/me/loaners",
              "exchange.hangar.read",
              true,
              null,
              "page.schema.json#/$defs/loanerPage"),
          new RelayOperation(
              "POST",
              "/me/loaners/changes",
              "/me/loaners/changes",
              "exchange.hangar.write",
              false,
              "change-set.schema.json#/$defs/loanerChangeSet",
              "change-result.schema.json"),
          new RelayOperation(
              "GET",
              "/me/org-demand",
              "/me/org-demand",
              "exchange.demand.read",
              false,
              null,
              "org-demand.schema.json"),
          new RelayOperation(
              "GET",
              "/me/org-units",
              "/me/org-units",
              "exchange.orgunits.read",
              false,
              null,
              "org-unit-list.schema.json"),
          new RelayOperation(
              "GET",
              "/org-stock",
              "/org-stock",
              "exchange.orgstock.read",
              true,
              null,
              "page.schema.json#/$defs/orgStockPage"),
          new RelayOperation(
              "GET",
              "/me/patch-change",
              "/me/patch-change",
              "exchange.patch.read",
              false,
              null,
              "patch-change.schema.json"),
          new RelayOperation(
              "POST",
              "/me/patch-change/home-location",
              "/me/patch-change/home-location",
              "exchange.patch.write",
              false,
              "patch-change.schema.json#/$defs/homeLocationChoice",
              "patch-change.schema.json#/$defs/homeLocationChosen"),
          new RelayOperation(
              "GET",
              "/me/refinery-orders",
              "/me/refinery-orders",
              "exchange.refinery.read",
              true,
              null,
              "page.schema.json#/$defs/refineryOrderPage"),
          new RelayOperation(
              "POST",
              "/me/refinery-orders/changes",
              "/me/refinery-orders/changes",
              "exchange.refinery.write",
              false,
              "change-set.schema.json#/$defs/refineryOrderChangeSet",
              "change-result.schema.json"),
          new RelayOperation(
              "GET",
              "/me/store-choices/receivers",
              "/me/store-choices/receivers",
              "exchange.refinery.store",
              false,
              null,
              "store-choice-receivers.schema.json"),
          new RelayOperation(
              "GET",
              "/me/store-choices/job-orders",
              "/me/store-choices/job-orders",
              "exchange.refinery.store",
              false,
              null,
              "store-choice-job-orders.schema.json"),
          new RelayOperation(
              "POST",
              "/org-stock/changes",
              "/org-stock/changes",
              "exchange.orgstock.write",
              false,
              "change-set.schema.json#/$defs/orgStockChangeSet",
              "change-result.schema.json"),
          new RelayOperation(
              "GET",
              "/org-stock/members",
              "/org-stock/members",
              "exchange.orgstock.write",
              false,
              null,
              "org-stock-members.schema.json"),
          new RelayOperation(
              "GET",
              "/org-stock/targets",
              "/org-stock/targets",
              "exchange.orgstock.write",
              false,
              null,
              "org-stock-targets.schema.json"),
          new RelayOperation(
              "POST",
              "/me/drafts/blueprints",
              "/me/drafts/blueprints",
              "exchange.drafts.blueprints",
              false,
              "blueprint-draft.schema.json",
              null),
          new RelayOperation(
              "POST",
              "/me/drafts/refinery-orders",
              "/me/drafts/refinery-orders",
              "exchange.drafts.refinery",
              false,
              "refinery-draft.schema.json",
              null),
          new RelayOperation(
              "GET",
              "/bank/accounts",
              "/bank/accounts",
              "exchange.bank.read",
              true,
              null,
              "page.schema.json#/$defs/bankAccountPage"),
          new RelayOperation(
              "GET",
              "/bank/accounts/{id}/bookings",
              "/bank/accounts/{id}/bookings",
              "exchange.bank.read",
              true,
              null,
              "page.schema.json#/$defs/bankBookingPage"),
          new RelayOperation(
              "GET",
              "/bank/accounts/{id}/balance-series",
              "/bank/accounts/{id}/balance-series",
              "exchange.bank.read",
              false,
              null,
              "bank-balance-series.schema.json"),
          new RelayOperation(
              "GET",
              "/bank/queue",
              "/bank/queue",
              "exchange.bank.queue",
              true,
              null,
              "bank-queue.schema.json"),
          new RelayOperation(
              "GET",
              "/bank/requests",
              "/bank/requests",
              "exchange.bank.read",
              true,
              null,
              "page.schema.json#/$defs/bankRequestPage"),
          new RelayOperation(
              "POST",
              "/bank/requests",
              "/bank/requests",
              "exchange.bank.request",
              false,
              "bank-request-write.schema.json#/$defs/raise",
              "bank-request-write.schema.json#/$defs/written"),
          new RelayOperation(
              "POST",
              "/bank/requests/{id}/correction",
              "/bank/requests/{id}/correction",
              "exchange.bank.request",
              false,
              "bank-request-write.schema.json#/$defs/correction",
              "bank-request-write.schema.json#/$defs/written"),
          new RelayOperation(
              "POST",
              "/bank/requests/{id}/cancel",
              "/bank/requests/{id}/cancel",
              "exchange.bank.request",
              false,
              "bank-request-write.schema.json#/$defs/cancel",
              "bank-request-write.schema.json#/$defs/cancelled"),
          new RelayOperation(
              "GET",
              JOB_ORDERS_PATH,
              JOB_ORDERS_PATH,
              "exchange.joborders.read",
              true,
              null,
              "page.schema.json#/$defs/jobOrderPage"),
          new RelayOperation(
              "GET",
              JOB_ORDERS_PATH + "/create-options",
              JOB_ORDERS_PATH + "/create-options",
              "exchange.joborders.write",
              false,
              null,
              "job-order-create-options.schema.json"),
          new RelayOperation(
              "POST",
              JOB_ORDERS_PATH,
              JOB_ORDERS_PATH,
              "exchange.joborders.write",
              false,
              "job-order-write.schema.json#/$defs/create",
              "job-order-write.schema.json#/$defs/created"),
          new RelayOperation(
              "POST",
              JOB_ORDERS_PATH + "/{id}/cancel",
              JOB_ORDERS_PATH + "/{id}/cancel",
              "exchange.joborders.write",
              false,
              "job-order-write.schema.json#/$defs/cancel",
              "job-order-write.schema.json#/$defs/written"),
          new RelayOperation(
              "POST",
              JOB_ORDERS_PATH + "/{id}/target",
              JOB_ORDERS_PATH + "/{id}/target",
              "exchange.joborders.write",
              false,
              "job-order-write.schema.json#/$defs/targetChange",
              "job-order-write.schema.json#/$defs/targetChanged"),
          new RelayOperation(
              "POST",
              JOB_ORDERS_PATH + "/{id}/comment",
              JOB_ORDERS_PATH + "/{id}/comment",
              "exchange.joborders.write",
              false,
              "job-order-write.schema.json#/$defs/comment",
              "job-order-write.schema.json#/$defs/written"),
          new RelayOperation(
              "GET",
              "/trade-routes/catalog",
              "/trade-routes/catalog",
              "exchange.traderoutes.plan",
              false,
              null,
              "trade-route-catalog.schema.json"),
          new RelayOperation(
              "GET",
              "/trade-routes/settings",
              "/trade-routes/settings",
              "exchange.traderoutes.plan",
              false,
              null,
              "trade-route-settings.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/search",
              "/trade-routes/jobs/search",
              "exchange.traderoutes.plan",
              false,
              "trade-route-request.schema.json",
              "trade-route-job.schema.json"),
          new RelayOperation(
              "GET",
              "/trade-routes/jobs/{id}",
              "/trade-routes/jobs/{id}",
              "exchange.traderoutes.plan",
              false,
              null,
              "trade-route-job.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/{id}/stop",
              "/trade-routes/jobs/{id}/stop",
              "exchange.traderoutes.plan",
              false,
              null,
              "trade-route-job.schema.json"),
          new RelayOperation(
              "GET",
              "/trade-routes/saved-routes",
              "/trade-routes/saved-routes",
              "exchange.traderoutes.read",
              false,
              null,
              "saved-trade-route-list.schema.json"),
          new RelayOperation(
              "GET",
              "/trade-routes/saved-routes/{id}",
              "/trade-routes/saved-routes/{id}",
              "exchange.traderoutes.read",
              false,
              null,
              "saved-trade-route.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/saved-routes",
              "/trade-routes/saved-routes",
              "exchange.traderoutes.write",
              false,
              "saved-trade-route-write.schema.json#/$defs/create",
              "saved-trade-route-write.schema.json#/$defs/written"),
          new RelayOperation(
              "POST",
              "/trade-routes/saved-routes/{id}/label",
              "/trade-routes/saved-routes/{id}/label",
              "exchange.traderoutes.write",
              false,
              "saved-trade-route-write.schema.json#/$defs/label",
              "saved-trade-route-write.schema.json#/$defs/written"),
          new RelayOperation(
              "POST",
              "/trade-routes/saved-routes/{id}/content",
              "/trade-routes/saved-routes/{id}/content",
              "exchange.traderoutes.write",
              false,
              "saved-trade-route-write.schema.json#/$defs/content",
              "saved-trade-route-write.schema.json#/$defs/written"),
          new RelayOperation(
              "POST",
              "/trade-routes/saved-routes/{id}/delete",
              "/trade-routes/saved-routes/{id}/delete",
              "exchange.traderoutes.write",
              false,
              "saved-trade-route-write.schema.json#/$defs/delete",
              "saved-trade-route-write.schema.json#/$defs/deleted"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/open-saved",
              "/trade-routes/jobs/open-saved",
              "exchange.traderoutes.plan",
              false,
              "trade-route-open.schema.json#/$defs/saved",
              "trade-route-job.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/open-shared",
              "/trade-routes/jobs/open-shared",
              "exchange.traderoutes.plan",
              false,
              "trade-route-open.schema.json#/$defs/shared",
              "trade-route-job.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/replan",
              "/trade-routes/jobs/replan",
              "exchange.traderoutes.plan",
              false,
              "trade-route-step.schema.json#/$defs/replan",
              "trade-route-job.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/optimise",
              "/trade-routes/jobs/optimise",
              "exchange.traderoutes.plan",
              false,
              "trade-route-step.schema.json#/$defs/optimise",
              "trade-route-job.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/candidates",
              "/trade-routes/jobs/candidates",
              "exchange.traderoutes.plan",
              false,
              "trade-route-step.schema.json#/$defs/candidates",
              "trade-route-job.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/jobs/alternatives",
              "/trade-routes/jobs/alternatives",
              "exchange.traderoutes.plan",
              false,
              "trade-route-step.schema.json#/$defs/alternatives",
              "trade-route-job.schema.json"),
          new RelayOperation(
              "GET",
              "/trade-routes/stop-ratings",
              "/trade-routes/stop-ratings",
              "exchange.stopratings.read",
              false,
              null,
              "stop-ratings.schema.json"),
          new RelayOperation(
              "GET",
              "/trade-routes/stop-ratings/mine",
              "/trade-routes/stop-ratings/mine",
              "exchange.stopratings.read",
              false,
              null,
              "stop-rating-reports.schema.json"),
          new RelayOperation(
              "POST",
              "/trade-routes/stop-ratings/reports",
              "/trade-routes/stop-ratings/reports",
              "exchange.stopratings.write",
              false,
              "stop-rating-write.schema.json#/$defs/report",
              "stop-rating-write.schema.json#/$defs/reported"),
          new RelayOperation(
              "POST",
              "/trade-routes/stop-ratings/reports/{id}/delete",
              "/trade-routes/stop-ratings/reports/{id}/delete",
              "exchange.stopratings.write",
              false,
              "stop-rating-write.schema.json#/$defs/delete",
              "stop-rating-write.schema.json#/$defs/deleted"));

  /** The query parameters a paged relay operation passes on. */
  public static final @Unmodifiable List<String> PAGE_PARAMETERS = List.of("cursor", "limit");

  /** The relay header naming the member the gateway acts for. */
  public static final String ON_BEHALF_OF_HEADER = "X-Ingest-On-Behalf-Of";

  /** The relay header naming the external client. */
  public static final String CLIENT_HEADER = "X-Exchange-Client";

  /** The relay header listing the relayed capabilities, comma-separated. */
  public static final String CAPABILITIES_HEADER = "X-Exchange-Capabilities";

  /** The relay header carrying the installation's DPoP key thumbprint. */
  public static final String INSTALLATION_HEADER = "X-Exchange-Installation";

  /** The relay header carrying the connection time in epoch seconds. */
  public static final String CONNECTED_AT_HEADER = "X-Exchange-Connected-At";

  /**
   * The header relaying the client's idempotency key of a bank raise or a job-order create; sent on
   * those routes only.
   */
  public static final String IDEMPOTENCY_KEY_HEADER = "X-Exchange-Idempotency-Key";

  /** The five relay headers, in the order above. */
  public static final @Unmodifiable List<String> RELAY_HEADERS =
      List.of(
          ON_BEHALF_OF_HEADER,
          CLIENT_HEADER,
          CAPABILITIES_HEADER,
          INSTALLATION_HEADER,
          CONNECTED_AT_HEADER);

  /** The forty-one capability scopes. */
  public static final @Unmodifiable Set<String> CAPABILITY_SCOPES =
      Set.of(
          CONNECT,
          "exchange.blueprints.read",
          "exchange.blueprints.write",
          "exchange.stock.read",
          "exchange.stock.write",
          "exchange.hangar.read",
          "exchange.hangar.write",
          "exchange.demand.read",
          "exchange.demand.details",
          "exchange.orgunits.read",
          "exchange.orgstock.read",
          "exchange.orgstock.details",
          "exchange.orgstock.write",
          "exchange.refinery.read",
          "exchange.refinery.write",
          "exchange.refinery.store",
          "exchange.drafts.blueprints",
          "exchange.drafts.refinery",
          "exchange.bank.read",
          "exchange.bank.request",
          "exchange.bank.queue",
          "exchange.patch.read",
          "exchange.patch.write",
          "exchange.joborders.read",
          "exchange.joborders.write",
          "exchange.catalog.manufacturers.read",
          "exchange.catalog.items.read",
          "exchange.catalog.blueprints.read",
          "exchange.catalog.commodities.read",
          "exchange.catalog.contracts.read",
          "exchange.catalog.factions.read",
          "exchange.catalog.ships.read",
          "exchange.catalog.loadouts.read",
          "exchange.catalog.starmap.read",
          "exchange.catalog.shops.read",
          "exchange.traderoutes.plan",
          "exchange.traderoutes.read",
          "exchange.traderoutes.write",
          "exchange.traderoutes.fly",
          "exchange.stopratings.read",
          "exchange.stopratings.write");

  /**
   * The capability scopes that gate no route of their own and add to the answer of another route's
   * capability (REQ-XCH-043, REQ-XCH-047).
   */
  public static final @Unmodifiable Set<String> ADDITIVE_SCOPES =
      Set.of("exchange.orgstock.details", "exchange.demand.details");

  /** The capability scopes no route demands (REQ-TXCH-002). */
  public static final @Unmodifiable Set<String> UNROUTED_SCOPES =
      Set.of("exchange.traderoutes.fly");

  /**
   * The registry gate's codes, each with the only status either side answers it with (REQ-XCH-025).
   */
  public static final @Unmodifiable Map<String, Integer> GATE_STATUSES =
      Map.ofEntries(
          Map.entry("EXCHANGE_DISABLED", 503),
          Map.entry("BANK_EXCHANGE_DISABLED", 503),
          Map.entry("JOB_ORDER_EXCHANGE_DISABLED", 503),
          Map.entry("JOB_ORDER_WRITES_DISABLED", 503),
          Map.entry("TRADE_ROUTES_DISABLED", 404),
          Map.entry("REGISTRY_UNAVAILABLE", 503),
          Map.entry("CLIENT_NOT_ALLOWED", 403),
          Map.entry("CLIENT_SUSPENDED", 403),
          Map.entry("INSTALLATION_REVOKED", 401),
          Map.entry("CLIENT_REVOKED", 401),
          Map.entry("SCOPE_MISSING", 403));

  /** The codes outside the gate a backend refusal reaches a client with, as they are. */
  public static final @Unmodifiable Set<String> PASSED_THROUGH_CODES =
      Set.of(
          "TERMS_NOT_ACCEPTED",
          "PENDING_APPROVAL",
          "NO_ROLE",
          "RATE_LIMITED",
          "ACTING_MEMBER_REFUSED",
          "NOT_PERMITTED",
          "NOT_FOUND",
          "NOT_BANK_STAFF",
          "SCHEMA_INVALID",
          "VERSION_CONFLICT",
          "PESSIMISTIC_LOCK",
          "HANGAR_LOANERS_BUSY",
          "CURSOR_EXPIRED",
          "MASS_CHANGE_CONFIRMATION_REQUIRED",
          "RELOCATION_PENDING",
          "BANK_JUSTIFICATION_REQUIRED",
          "BANK_SELF_TRANSFER",
          "BANK_REQUEST_NOT_PENDING",
          "BANK_REQUEST_ALREADY_APPROVED",
          "BANK_OPEN_REQUEST_CAP",
          "HOME_LOCATION_NOT_ASKED",
          "HOME_LOCATION_ALREADY_CHOSEN",
          "HOME_LOCATION_PHASE_CHANGED",
          "HOME_LOCATION_NOT_OFFERED",
          "JOB_ORDER_UNITS_NOT_OFFERED",
          "JOB_ORDER_OPEN_ORDER_CAP",
          "JOB_ORDER_DAILY_CREATE_CAP",
          "JOB_ORDER_RESPONSIBILITY_INVALID",
          "JOB_ORDER_CLOSED",
          "JOB_ORDER_MONEY_STARTED",
          "JOB_ORDER_TARGET_TOO_LOW",
          "CATALOG_VERSION_EXPIRED",
          "CATALOG_NOT_READY",
          "TRADE_ROUTE_DAILY_CAP",
          "TRADE_ROUTE_BUDGET_EXCEEDED",
          "TRADE_ROUTE_SEARCH_BUSY",
          "TRADE_ROUTE_LONG_SLOT_FULL",
          "TRADE_ROUTE_FAST_LANE_BUSY",
          "TRADE_ROUTE_EDIT_LIMIT_REACHED",
          "TRADE_ROUTE_SAVED_LIMIT_REACHED",
          "TRADE_ROUTE_JOB_EXPIRED",
          "TRADE_ROUTE_BASE_NOT_USABLE",
          "TRADE_ROUTE_UNKNOWN_REFERENCE",
          "TRADE_ROUTE_STOPS_INVALID",
          "TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT",
          "TRADE_ROUTE_SYSTEM_UNREACHABLE",
          "TRADE_ROUTE_POSITION_INVALID",
          "TRADE_ROUTE_MARK_INVALID",
          "TRADE_ROUTE_PATH_NOT_FITTING",
          "TRADE_ROUTE_BUILD_START_INVALID",
          "TRADE_ROUTE_HOLD_NOT_ALLOWED",
          "TRADE_ROUTE_NOT_FOUND",
          "TRADE_ROUTE_SHARE_NOT_FOUND",
          "TRADE_ROUTE_NO_FLIGHT",
          "TRADE_ROUTE_FLIGHT_RUNNING",
          "TRADE_ROUTE_TICK_OUT_OF_BOUNDS");

  /** The backend-wide codes the gateway translates into a code of the exchange registry. */
  public static final @Unmodifiable Map<String, String> TRANSLATED_CODES =
      Map.of(
          "ACCESS_DENIED", "NOT_PERMITTED",
          "VALIDATION_FAILED", "SCHEMA_INVALID",
          "BAD_REQUEST", "SCHEMA_INVALID",
          "OPTIMISTIC_LOCK", "VERSION_CONFLICT",
          "CONSTRAINT_VIOLATION", "SCHEMA_INVALID",
          "RATE_LIMIT_EXCEEDED", "RATE_LIMITED");

  /** The Redis key the backend writes the registry mirror under by default. */
  public static final String REGISTRY_KEY = "exchange:registry";

  /** The registry mirror document's format version. */
  public static final int REGISTRY_SCHEMA_VERSION = 1;

  /** The registry status that admits a client. */
  public static final String REGISTRY_STATUS_ACTIVE = "ACTIVE";

  /** The registry mirror document's top-level members. */
  public static final @Unmodifiable List<String> REGISTRY_DOCUMENT_FIELDS =
      List.of(
          "schemaVersion",
          "revision",
          "writtenAt",
          "enabled",
          "bankEnabled",
          "jobOrdersEnabled",
          "jobOrderWritesEnabled",
          "tradeRoutesEnabled",
          "clients");

  /** The members of one client in the registry mirror document. */
  public static final @Unmodifiable List<String> REGISTRY_CLIENT_FIELDS =
      List.of(
          "displayName",
          "status",
          "capabilities",
          "minClientVersion",
          "requestsPerMinute",
          "writesPerDay",
          "catalogMemberRequestsPerMinute",
          "catalogClientRequestsPerMinute",
          "catalogTransfersPerDay");

  /**
   * The registry mirror document the backend writes for {@link #REGISTRY_SAMPLE_REVISION}, {@link
   * #REGISTRY_SAMPLE_WRITTEN_AT}, every switch on and the two clients it lists, and the gateway
   * reads in full.
   */
  public static final String REGISTRY_SAMPLE =
      """
      {"schemaVersion":1,"revision":42,"writtenAt":"2026-10-01T12:00:00Z","enabled":true,\
      "bankEnabled":true,"jobOrdersEnabled":true,"jobOrderWritesEnabled":true,\
      "tradeRoutesEnabled":true,"clients":{\
      "sx-tool":{"displayName":"SC Extractor","status":"SUSPENDED",\
      "capabilities":["exchange.connect"],"minClientVersion":null,\
      "requestsPerMinute":null,"writesPerDay":null,"catalogMemberRequestsPerMinute":null,\
      "catalogClientRequestsPerMinute":null,"catalogTransfersPerDay":null},\
      "versekit":{"displayName":"VerseKit","status":"ACTIVE",\
      "capabilities":["exchange.connect","exchange.stock.read"],"minClientVersion":"2.0.0",\
      "requestsPerMinute":120,"writesPerDay":500,"catalogMemberRequestsPerMinute":30,\
      "catalogClientRequestsPerMinute":300,"catalogTransfersPerDay":5}}}\
      """;

  /** The revision {@link #REGISTRY_SAMPLE} carries. */
  public static final long REGISTRY_SAMPLE_REVISION = 42L;

  /** The write time {@link #REGISTRY_SAMPLE} carries. */
  public static final String REGISTRY_SAMPLE_WRITTEN_AT = "2026-10-01T12:00:00Z";

  /** The Redis key prefix of an installation the member disconnected. */
  public static final String DENY_PREFIX = "exchange:deny:";

  /** The Redis key prefix of a member's whole-client revocation. */
  public static final String REVOKED_PREFIX = "exchange:revoked:";

  /** The Redis key prefix of a staged browser handoff. */
  public static final String HANDOFF_PREFIX = "ingest:handoff:";

  /** The members of a staged handoff's value. */
  public static final @Unmodifiable List<String> HANDOFF_FIELDS = List.of("kind", "draftJson");

  /** The kinds of a staged handoff. */
  public static final @Unmodifiable List<String> HANDOFF_KINDS =
      List.of("REFINERY", "BLUEPRINT", "MASS_CHANGE");

  /** The members of a staged mass change the confirmation page reads. */
  public static final @Unmodifiable Set<String> MASS_CHANGE_FIELDS =
      Set.of("clientId", "installationKey", "resource", "stagedAt", "changeSet");

  /** Not instantiable. */
  private ExchangeSeam() {}

  /**
   * Returns the Redis key of a disconnected installation.
   *
   * @param keyThumbprint the installation's DPoP key thumbprint
   * @return {@code exchange:deny:<thumbprint>}
   */
  public static @NotNull String denyKey(@NotNull String keyThumbprint) {
    return DENY_PREFIX + keyThumbprint;
  }

  /**
   * Returns the Redis key of a member's whole-client revocation.
   *
   * @param clientId the registry client id
   * @param member the member's subject
   * @return {@code exchange:revoked:<clientId>:<member>}
   */
  public static @NotNull String revokedKey(@NotNull String clientId, @NotNull String member) {
    return REVOKED_PREFIX + clientId + ":" + member;
  }

  /**
   * Returns the Redis key of a staged handoff.
   *
   * @param member the member's subject
   * @param handoffId the handoff id
   * @return {@code ingest:handoff:<member>:<handoffId>}
   */
  public static @NotNull String handoffKey(@NotNull String member, @NotNull String handoffId) {
    return HANDOFF_PREFIX + member + ":" + handoffId;
  }

  /**
   * Returns every relay operation as {@code METHOD /api/v1/exchange/...}.
   *
   * @return one entry per operation of {@link #OPERATIONS}
   */
  public static @NotNull @Unmodifiable Set<String> relayOperations() {
    Set<String> operations = new TreeSet<>();
    OPERATIONS.forEach(operation -> operations.add(operation.relayed()));
    return Set.copyOf(operations);
  }

  /**
   * Returns every backend path the relay targets.
   *
   * @return one entry per backend path of {@link #OPERATIONS}
   */
  public static @NotNull @Unmodifiable Set<String> relayPaths() {
    Set<String> paths = new TreeSet<>();
    OPERATIONS.forEach(operation -> paths.add(RELAY_PREFIX + operation.relayPath()));
    return Set.copyOf(paths);
  }

  /**
   * One operation of the relay seam.
   *
   * @param method the HTTP method on both sides
   * @param gatewayPath the gateway route below {@link #GATEWAY_PREFIX} that relays it, empty for
   *     the service document
   * @param relayPath the backend path below {@link #RELAY_PREFIX}
   * @param capability the capability both sides demand, or {@link #PER_KIND_CAPABILITY}
   * @param paged whether the relay passes {@link #PAGE_PARAMETERS} on
   * @param requestSchema the published schema of the body, or {@code null} for none
   * @param responseSchema the published schema of the backend's answer, or of its {@code
   *     answerMember}; {@code null} when the gateway stages the answer instead of relaying it
   * @param answerMember the one member of the answer the gateway takes over, or {@code null} when
   *     it relays the whole answer
   */
  public record RelayOperation(
      @NotNull String method,
      @NotNull String gatewayPath,
      @NotNull String relayPath,
      @NotNull String capability,
      boolean paged,
      @Nullable String requestSchema,
      @Nullable String responseSchema,
      @Nullable String answerMember) {

    /**
     * Creates an operation whose whole answer the gateway relays.
     *
     * @param method the HTTP method on both sides
     * @param gatewayPath the gateway route below {@link #GATEWAY_PREFIX}
     * @param relayPath the backend path below {@link #RELAY_PREFIX}
     * @param capability the capability both sides demand, or {@link #PER_KIND_CAPABILITY}
     * @param paged whether the relay passes {@link #PAGE_PARAMETERS} on
     * @param requestSchema the published schema of the body, or {@code null} for none
     * @param responseSchema the published schema of the answer, or {@code null} when it is staged
     */
    public RelayOperation(
        @NotNull String method,
        @NotNull String gatewayPath,
        @NotNull String relayPath,
        @NotNull String capability,
        boolean paged,
        @Nullable String requestSchema,
        @Nullable String responseSchema) {
      this(method, gatewayPath, relayPath, capability, paged, requestSchema, responseSchema, null);
    }

    /**
     * Renders the backend side as {@code GET /api/v1/exchange/me/stock}.
     *
     * @return the method and the full backend path
     */
    public @NotNull String relayed() {
      return method + " " + RELAY_PREFIX + relayPath;
    }

    /**
     * Renders the gateway side as {@code GET /exchange/v1/me/stock}.
     *
     * @return the method and the full gateway path
     */
    public @NotNull String gateway() {
      return method + " " + GATEWAY_PREFIX + gatewayPath;
    }

    /**
     * Tells whether the operation admits any other usable capability until the end of the catalogue
     * scope transition.
     *
     * @return {@code true} when {@link #SCOPE_TRANSITION_PATHS} lists the gateway route
     */
    public boolean scopeTransition() {
      return SCOPE_TRANSITION_PATHS.contains(gatewayPath);
    }
  }
}
