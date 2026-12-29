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

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.http.HttpMethod;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * The authenticated exchange routes and the capability each needs (REQ-XCH-001, REQ-XCH-004). Deny
 * by default: a path or method not listed here is {@code 404 NOT_FOUND}.
 */
public final class ExchangeRoutes {

  /** The base capability. */
  public static final String CONNECT = "exchange.connect";

  /**
   * Stands for the capability of {@code catalog/resolve}: the read scope of the catalogue domain
   * the request's {@code kind} resolves, {@link #RESOLVE_KIND_SCOPES} (REQ-CATX-028).
   */
  public static final String PER_KIND = "kind";

  /**
   * The read scope each {@code catalog/resolve} kind needs (REQ-CATX-028); a new kind needs one
   * entry here and one in the backend's {@code ExchangeGate}.
   */
  public static final @Unmodifiable Map<String, String> RESOLVE_KIND_SCOPES =
      Map.of(
          "BLUEPRINT", "exchange.catalog.blueprints.read",
          "ITEM", "exchange.catalog.items.read",
          "MATERIAL", "exchange.catalog.commodities.read",
          "SHIP_TYPE", "exchange.catalog.ships.read");

  /** The gateway path every exchange route lies below. */
  public static final String GATEWAY = "/exchange/v1";

  /** The prefix of the member's own resources below {@link #GATEWAY}. */
  public static final String MEMBER = "/me/";

  /** The member's blueprint feed below {@link #GATEWAY}. */
  public static final String MEMBER_BLUEPRINTS = MEMBER + "blueprints";

  /** The member's stock feed below {@link #GATEWAY}. */
  public static final String MEMBER_STOCK = MEMBER + "stock";

  /** The member's ship feed below {@link #GATEWAY}. */
  public static final String MEMBER_SHIPS = MEMBER + "ships";

  /** The member's loaner feed below {@link #GATEWAY} (REQ-XCH-058, REQ-XCH-060). */
  public static final String MEMBER_LOANERS = MEMBER + "loaners";

  /** The member's loadout feed below {@link #GATEWAY} (REQ-LXCH-003). */
  public static final String MEMBER_LOADOUTS = MEMBER + "loadouts";

  /** The private notes of a loadout below its id (REQ-LXCH-007). */
  public static final String NOTES = "/notes";

  /** The share of a loadout below its id (REQ-LXCH-009). */
  public static final String SHARE = "/share";

  /** Ends the share of a loadout, below {@link #SHARE} (REQ-LXCH-009). */
  public static final String END = "/end";

  /** Copies a shared loadout onto an own ship, below {@link #MEMBER_LOADOUTS} (REQ-LXCH-009). */
  public static final String TAKE_OVER = "/take-over";

  /** Opens a share code, below {@link #GATEWAY} (REQ-LXCH-009). */
  public static final String OPEN_SHARE_CODE = "/share-codes/open";

  /** The resolved view of a loadout below its id (REQ-LXCH-004). */
  public static final String RESOLVED = "/resolved";

  /** The member's patch-change read below {@link #GATEWAY} (REQ-PATCH-050). */
  public static final String MEMBER_PATCH_CHANGE = MEMBER + "patch-change";

  /** The member's home-location choice below {@link #MEMBER_PATCH_CHANGE} (REQ-PATCH-052). */
  public static final String HOME_LOCATION = "/home-location";

  /** The member's refinery-order feed below {@link #GATEWAY}. */
  public static final String MEMBER_REFINERY_ORDERS = MEMBER + "refinery-orders";

  /** The manufacturers catalogue domain's entry point below {@link #GATEWAY} (REQ-CATX-011). */
  public static final String CATALOG_MANUFACTURERS = "/catalog/manufacturers";

  /** The items catalogue domain's entry point below {@link #GATEWAY} (REQ-CATX-013). */
  public static final String CATALOG_ITEMS = "/catalog/items";

  /** The blueprints catalogue domain's entry point below {@link #GATEWAY} (REQ-CATX-018). */
  public static final String CATALOG_BLUEPRINTS = "/catalog/blueprints";

  /** The commodities catalogue domain's entry point below {@link #GATEWAY} (REQ-CATX-019). */
  public static final String CATALOG_COMMODITIES = "/catalog/commodities";

  /** The blueprint pools catalogue domain, read under the blueprints' scope (REQ-CATX-020). */
  public static final String CATALOG_BLUEPRINT_POOLS = "/catalog/blueprint-pools";

  /** The contracts catalogue domain's entry point below {@link #GATEWAY} (REQ-CATX-021). */
  public static final String CATALOG_CONTRACTS = "/catalog/contracts";

  /** The contract scenarios catalogue domain, read under the contracts' scope (REQ-CATX-022). */
  public static final String CATALOG_CONTRACT_SCENARIOS = "/catalog/contract-scenarios";

  /** The factions catalogue domain's entry point below {@link #GATEWAY} (REQ-CATX-023). */
  public static final String CATALOG_FACTIONS = "/catalog/factions";

  /** The ships catalogue domain's entry point below {@link #GATEWAY} (REQ-CATX-024). */
  public static final String CATALOG_SHIPS = "/catalog/ships";

  /** The loadouts catalogue domain's entry point below {@link #GATEWAY} (REQ-CATX-025). */
  public static final String CATALOG_LOADOUTS = "/catalog/loadouts";

  /** The starmap catalogue domain's entry point below {@link #GATEWAY} (REQ-CATX-026). */
  public static final String CATALOG_STARMAP = "/catalog/starmap";

  /** The shops catalogue domain's entry point below {@link #GATEWAY} (REQ-CATX-027). */
  public static final String CATALOG_SHOPS = "/catalog/shops";

  /** One snapshot page below a catalogue domain's entry point (REQ-CATX-005). */
  public static final String CATALOG_PAGE = "/v/{version}/{page}";

  /** A snapshot version: a positive integer of at most 18 digits, so it fits a {@code long}. */
  public static final Pattern CATALOG_VERSION = Pattern.compile("^[1-9][0-9]{0,17}$");

  /** A snapshot page number: a positive integer of at most 6 digits. */
  public static final Pattern CATALOG_PAGE_NUMBER = Pattern.compile("^[1-9][0-9]{0,5}$");

  /** The manufacturers domain's name in the catalogue limits (REQ-CATX-014). */
  public static final String CATALOG_DOMAIN_MANUFACTURERS = "manufacturers";

  /** The items domain's name in the catalogue limits (REQ-CATX-014). */
  public static final String CATALOG_DOMAIN_ITEMS = "items";

  /** The blueprints domain's name in the catalogue limits (REQ-CATX-014). */
  public static final String CATALOG_DOMAIN_BLUEPRINTS = "blueprints";

  /** The commodities domain's name in the catalogue limits (REQ-CATX-014). */
  public static final String CATALOG_DOMAIN_COMMODITIES = "commodities";

  /** The blueprint pools domain's name in the catalogue limits (REQ-CATX-014). */
  public static final String CATALOG_DOMAIN_BLUEPRINT_POOLS = "blueprint-pools";

  /** The contracts domain's name in the catalogue limits (REQ-CATX-014). */
  public static final String CATALOG_DOMAIN_CONTRACTS = "contracts";

  /** The contract scenarios domain's name in the catalogue limits (REQ-CATX-014). */
  public static final String CATALOG_DOMAIN_CONTRACT_SCENARIOS = "contract-scenarios";

  /** The factions domain's name in the catalogue limits (REQ-CATX-014). */
  public static final String CATALOG_DOMAIN_FACTIONS = "factions";

  /** The ships domain's name in the catalogue limits (REQ-CATX-014). */
  public static final String CATALOG_DOMAIN_SHIPS = "ships";

  /** The loadouts domain's name in the catalogue limits (REQ-CATX-014). */
  public static final String CATALOG_DOMAIN_LOADOUTS = "loadouts";

  /** The starmap domain's name in the catalogue limits (REQ-CATX-014). */
  public static final String CATALOG_DOMAIN_STARMAP = "starmap";

  /** The shops domain's name in the catalogue limits (REQ-CATX-014). */
  public static final String CATALOG_DOMAIN_SHOPS = "shops";

  /** Every catalogue domain a route serves, the bounded {@code domain} metric label. */
  public static final @Unmodifiable List<String> CATALOG_DOMAINS =
      List.of(
          CATALOG_DOMAIN_MANUFACTURERS,
          CATALOG_DOMAIN_ITEMS,
          CATALOG_DOMAIN_BLUEPRINTS,
          CATALOG_DOMAIN_COMMODITIES,
          CATALOG_DOMAIN_BLUEPRINT_POOLS,
          CATALOG_DOMAIN_CONTRACTS,
          CATALOG_DOMAIN_CONTRACT_SCENARIOS,
          CATALOG_DOMAIN_FACTIONS,
          CATALOG_DOMAIN_SHIPS,
          CATALOG_DOMAIN_LOADOUTS,
          CATALOG_DOMAIN_STARMAP,
          CATALOG_DOMAIN_SHOPS);

  /**
   * The catalogue domain each {@code catalog/resolve} kind counts against in the daily transfer cap
   * (REQ-CATX-014), the domain whose read scope {@link #RESOLVE_KIND_SCOPES} names.
   */
  public static final @Unmodifiable Map<String, String> RESOLVE_KIND_DOMAINS =
      Map.of(
          "BLUEPRINT", CATALOG_DOMAIN_BLUEPRINTS,
          "ITEM", CATALOG_DOMAIN_ITEMS,
          "MATERIAL", CATALOG_DOMAIN_COMMODITIES,
          "SHIP_TYPE", CATALOG_DOMAIN_SHIPS);

  /** The snapshot variant the member's catalogue routes serve (REQ-CATX-002). */
  public static final String CATALOG_MEMBER_VARIANT = "member";

  /** The path variable of a catalogue page's snapshot version. */
  private static final String VERSION_VARIABLE = "version";

  /** The path variable of a catalogue page's page number. */
  private static final String PAGE_VARIABLE = "page";

  /** The change-set path below each of the member's feeds. */
  public static final String CHANGES = "/changes";

  /** The loaner matrix below {@link #GATEWAY}, beside the member's routes (REQ-XCH-059). */
  public static final String LOANER_MATRIX = "/loaner-matrix";

  /**
   * The root of the bank route family, which the bank switch gates (REQ-BXCH-006): every path at or
   * below it, whether a route serves it or not.
   */
  public static final String BANK_PATH = "/exchange/v1/bank";

  /**
   * The root of the job-order route family, which the job-order family switch gates and, for its
   * {@code POST}s, the job-order writes switch (REQ-OXCH-009): every path at or below it, whether a
   * route serves it or not.
   */
  public static final String JOB_ORDERS_PATH = "/exchange/v1/job-orders";

  /** The root of the trade-route family, which closes with the route tool's switch. */
  public static final String TRADE_ROUTES_PATH = "/exchange/v1/trade-routes";

  /** Every authenticated exchange route. */
  public static final @Unmodifiable List<Route> ROUTES =
      List.of(
          route(HttpMethod.GET, GATEWAY, CONNECT),
          route(HttpMethod.POST, "/exchange/v1/me/installation", CONNECT),
          route(HttpMethod.POST, "/exchange/v1/me/account-check", CONNECT),
          transition(HttpMethod.POST, "/exchange/v1/catalog/resolve", PER_KIND),
          transition(
              HttpMethod.GET, "/exchange/v1/catalog/locations", "exchange.catalog.starmap.read"),
          catalog(
              GATEWAY + CATALOG_MANUFACTURERS,
              "exchange.catalog.manufacturers.read",
              CATALOG_DOMAIN_MANUFACTURERS,
              false),
          catalog(
              GATEWAY + CATALOG_MANUFACTURERS + CATALOG_PAGE,
              "exchange.catalog.manufacturers.read",
              CATALOG_DOMAIN_MANUFACTURERS,
              true),
          catalog(
              GATEWAY + CATALOG_ITEMS, "exchange.catalog.items.read", CATALOG_DOMAIN_ITEMS, false),
          catalog(
              GATEWAY + CATALOG_ITEMS + CATALOG_PAGE,
              "exchange.catalog.items.read",
              CATALOG_DOMAIN_ITEMS,
              true),
          catalog(
              GATEWAY + CATALOG_BLUEPRINTS,
              "exchange.catalog.blueprints.read",
              CATALOG_DOMAIN_BLUEPRINTS,
              false),
          catalog(
              GATEWAY + CATALOG_BLUEPRINTS + CATALOG_PAGE,
              "exchange.catalog.blueprints.read",
              CATALOG_DOMAIN_BLUEPRINTS,
              true),
          catalog(
              GATEWAY + CATALOG_COMMODITIES,
              "exchange.catalog.commodities.read",
              CATALOG_DOMAIN_COMMODITIES,
              false),
          catalog(
              GATEWAY + CATALOG_COMMODITIES + CATALOG_PAGE,
              "exchange.catalog.commodities.read",
              CATALOG_DOMAIN_COMMODITIES,
              true),
          catalog(
              GATEWAY + CATALOG_BLUEPRINT_POOLS,
              "exchange.catalog.blueprints.read",
              CATALOG_DOMAIN_BLUEPRINT_POOLS,
              false),
          catalog(
              GATEWAY + CATALOG_BLUEPRINT_POOLS + CATALOG_PAGE,
              "exchange.catalog.blueprints.read",
              CATALOG_DOMAIN_BLUEPRINT_POOLS,
              true),
          catalog(
              GATEWAY + CATALOG_CONTRACTS,
              "exchange.catalog.contracts.read",
              CATALOG_DOMAIN_CONTRACTS,
              false),
          catalog(
              GATEWAY + CATALOG_CONTRACTS + CATALOG_PAGE,
              "exchange.catalog.contracts.read",
              CATALOG_DOMAIN_CONTRACTS,
              true),
          catalog(
              GATEWAY + CATALOG_CONTRACT_SCENARIOS,
              "exchange.catalog.contracts.read",
              CATALOG_DOMAIN_CONTRACT_SCENARIOS,
              false),
          catalog(
              GATEWAY + CATALOG_CONTRACT_SCENARIOS + CATALOG_PAGE,
              "exchange.catalog.contracts.read",
              CATALOG_DOMAIN_CONTRACT_SCENARIOS,
              true),
          catalog(
              GATEWAY + CATALOG_FACTIONS,
              "exchange.catalog.factions.read",
              CATALOG_DOMAIN_FACTIONS,
              false),
          catalog(
              GATEWAY + CATALOG_FACTIONS + CATALOG_PAGE,
              "exchange.catalog.factions.read",
              CATALOG_DOMAIN_FACTIONS,
              true),
          catalog(
              GATEWAY + CATALOG_SHIPS, "exchange.catalog.ships.read", CATALOG_DOMAIN_SHIPS, false),
          catalog(
              GATEWAY + CATALOG_SHIPS + CATALOG_PAGE,
              "exchange.catalog.ships.read",
              CATALOG_DOMAIN_SHIPS,
              true),
          catalog(
              GATEWAY + CATALOG_LOADOUTS,
              "exchange.catalog.loadouts.read",
              CATALOG_DOMAIN_LOADOUTS,
              false),
          catalog(
              GATEWAY + CATALOG_LOADOUTS + CATALOG_PAGE,
              "exchange.catalog.loadouts.read",
              CATALOG_DOMAIN_LOADOUTS,
              true),
          catalog(
              GATEWAY + CATALOG_STARMAP,
              "exchange.catalog.starmap.read",
              CATALOG_DOMAIN_STARMAP,
              false),
          catalog(
              GATEWAY + CATALOG_STARMAP + CATALOG_PAGE,
              "exchange.catalog.starmap.read",
              CATALOG_DOMAIN_STARMAP,
              true),
          catalog(
              GATEWAY + CATALOG_SHOPS, "exchange.catalog.shops.read", CATALOG_DOMAIN_SHOPS, false),
          catalog(
              GATEWAY + CATALOG_SHOPS + CATALOG_PAGE,
              "exchange.catalog.shops.read",
              CATALOG_DOMAIN_SHOPS,
              true),
          route(HttpMethod.GET, GATEWAY + LOANER_MATRIX, "exchange.hangar.read"),
          route(HttpMethod.GET, GATEWAY + MEMBER_BLUEPRINTS, "exchange.blueprints.read"),
          write(
              HttpMethod.POST, GATEWAY + MEMBER_BLUEPRINTS + CHANGES, "exchange.blueprints.write"),
          route(HttpMethod.GET, GATEWAY + MEMBER_STOCK, "exchange.stock.read"),
          write(HttpMethod.POST, GATEWAY + MEMBER_STOCK + CHANGES, "exchange.stock.write"),
          route(HttpMethod.GET, GATEWAY + MEMBER_SHIPS, "exchange.hangar.read"),
          write(HttpMethod.POST, GATEWAY + MEMBER_SHIPS + CHANGES, "exchange.hangar.write"),
          route(HttpMethod.GET, GATEWAY + MEMBER_LOANERS, "exchange.hangar.read"),
          write(HttpMethod.POST, GATEWAY + MEMBER_LOANERS + CHANGES, "exchange.hangar.write"),
          route(HttpMethod.GET, GATEWAY + MEMBER_LOADOUTS, "exchange.loadouts.read"),
          route(
              HttpMethod.GET,
              GATEWAY + MEMBER_LOADOUTS + "/{id}" + RESOLVED,
              "exchange.loadouts.read"),
          write(HttpMethod.POST, GATEWAY + MEMBER_LOADOUTS + CHANGES, "exchange.loadouts.write"),
          route(
              HttpMethod.GET,
              GATEWAY + MEMBER_LOADOUTS + "/{id}" + NOTES,
              "exchange.loadouts.notes"),
          write(
              HttpMethod.POST,
              GATEWAY + MEMBER_LOADOUTS + "/{id}" + NOTES + CHANGES,
              "exchange.loadouts.notes"),
          write(
              HttpMethod.POST,
              GATEWAY + MEMBER_LOADOUTS + "/{id}" + SHARE,
              "exchange.loadouts.share"),
          write(
              HttpMethod.POST,
              GATEWAY + MEMBER_LOADOUTS + "/{id}" + SHARE + END,
              "exchange.loadouts.share"),
          write(HttpMethod.POST, GATEWAY + MEMBER_LOADOUTS + TAKE_OVER, "exchange.loadouts.write"),
          route(HttpMethod.POST, GATEWAY + OPEN_SHARE_CODE, "exchange.loadouts.read")
              .orWith("exchange.traderoutes.plan"),
          route(HttpMethod.GET, GATEWAY + MEMBER_REFINERY_ORDERS, "exchange.refinery.read"),
          write(
              HttpMethod.POST,
              GATEWAY + MEMBER_REFINERY_ORDERS + CHANGES,
              "exchange.refinery.write"),
          route(
              HttpMethod.GET, "/exchange/v1/me/store-choices/receivers", "exchange.refinery.store"),
          route(
              HttpMethod.GET,
              "/exchange/v1/me/store-choices/job-orders",
              "exchange.refinery.store"),
          route(HttpMethod.GET, "/exchange/v1/me/org-demand", "exchange.demand.read"),
          route(HttpMethod.GET, "/exchange/v1/me/org-units", "exchange.orgunits.read"),
          route(HttpMethod.GET, GATEWAY + MEMBER_PATCH_CHANGE, "exchange.patch.read"),
          write(
              HttpMethod.POST,
              GATEWAY + MEMBER_PATCH_CHANGE + HOME_LOCATION,
              "exchange.patch.write"),
          route(HttpMethod.GET, "/exchange/v1/org-stock", "exchange.orgstock.read"),
          write(HttpMethod.POST, "/exchange/v1/org-stock/changes", "exchange.orgstock.write"),
          route(HttpMethod.GET, "/exchange/v1/org-stock/members", "exchange.orgstock.write"),
          route(HttpMethod.GET, "/exchange/v1/org-stock/targets", "exchange.orgstock.write"),
          write(HttpMethod.POST, "/exchange/v1/me/drafts/blueprints", "exchange.drafts.blueprints"),
          write(
              HttpMethod.POST,
              "/exchange/v1/me/drafts/refinery-orders",
              "exchange.drafts.refinery"),
          route(HttpMethod.GET, BANK_PATH + "/accounts", "exchange.bank.read"),
          route(HttpMethod.GET, BANK_PATH + "/accounts/{id}/bookings", "exchange.bank.read"),
          route(HttpMethod.GET, BANK_PATH + "/accounts/{id}/balance-series", "exchange.bank.read"),
          route(HttpMethod.GET, BANK_PATH + "/queue", "exchange.bank.queue"),
          route(HttpMethod.GET, BANK_PATH + "/requests", "exchange.bank.read"),
          write(HttpMethod.POST, BANK_PATH + "/requests", "exchange.bank.request"),
          write(HttpMethod.POST, BANK_PATH + "/requests/{id}/correction", "exchange.bank.request"),
          write(HttpMethod.POST, BANK_PATH + "/requests/{id}/cancel", "exchange.bank.request"),
          route(HttpMethod.GET, JOB_ORDERS_PATH, "exchange.joborders.read"),
          route(HttpMethod.GET, JOB_ORDERS_PATH + "/create-options", "exchange.joborders.write"),
          write(HttpMethod.POST, JOB_ORDERS_PATH, "exchange.joborders.write"),
          write(HttpMethod.POST, JOB_ORDERS_PATH + "/{id}/cancel", "exchange.joborders.write"),
          write(HttpMethod.POST, JOB_ORDERS_PATH + "/{id}/target", "exchange.joborders.write"),
          write(HttpMethod.POST, JOB_ORDERS_PATH + "/{id}/comment", "exchange.joborders.write"),
          route(HttpMethod.GET, TRADE_ROUTES_PATH + "/catalog", "exchange.traderoutes.plan"),
          route(HttpMethod.GET, TRADE_ROUTES_PATH + "/settings", "exchange.traderoutes.plan"),
          route(HttpMethod.POST, TRADE_ROUTES_PATH + "/jobs/search", "exchange.traderoutes.plan"),
          route(HttpMethod.GET, TRADE_ROUTES_PATH + "/jobs/{id}", "exchange.traderoutes.plan"),
          route(
              HttpMethod.POST, TRADE_ROUTES_PATH + "/jobs/{id}/stop", "exchange.traderoutes.plan"),
          route(HttpMethod.GET, TRADE_ROUTES_PATH + "/saved-routes", "exchange.traderoutes.read"),
          route(
              HttpMethod.GET,
              TRADE_ROUTES_PATH + "/saved-routes/{id}",
              "exchange.traderoutes.read"),
          write(HttpMethod.POST, TRADE_ROUTES_PATH + "/saved-routes", "exchange.traderoutes.write"),
          write(
              HttpMethod.POST,
              TRADE_ROUTES_PATH + "/saved-routes/{id}/label",
              "exchange.traderoutes.write"),
          write(
              HttpMethod.POST,
              TRADE_ROUTES_PATH + "/saved-routes/{id}/content",
              "exchange.traderoutes.write"),
          write(
              HttpMethod.POST,
              TRADE_ROUTES_PATH + "/saved-routes/{id}/delete",
              "exchange.traderoutes.write"),
          route(HttpMethod.GET, TRADE_ROUTES_PATH + "/flight", "exchange.traderoutes.fly"),
          route(HttpMethod.GET, TRADE_ROUTES_PATH + "/flight/history", "exchange.traderoutes.fly"),
          write(HttpMethod.POST, TRADE_ROUTES_PATH + "/flight", "exchange.traderoutes.fly"),
          write(
              HttpMethod.POST, TRADE_ROUTES_PATH + "/flight/position", "exchange.traderoutes.fly"),
          write(
              HttpMethod.POST,
              TRADE_ROUTES_PATH + "/flight/loading-jobs/{id}",
              "exchange.traderoutes.fly"),
          write(HttpMethod.POST, TRADE_ROUTES_PATH + "/flight/marks", "exchange.traderoutes.fly"),
          write(HttpMethod.POST, TRADE_ROUTES_PATH + "/flight/undo", "exchange.traderoutes.fly"),
          write(HttpMethod.POST, TRADE_ROUTES_PATH + "/flight/redo", "exchange.traderoutes.fly"),
          write(HttpMethod.POST, TRADE_ROUTES_PATH + "/flight/finish", "exchange.traderoutes.fly"),
          write(HttpMethod.POST, TRADE_ROUTES_PATH + "/flight/abandon", "exchange.traderoutes.fly"),
          write(
              HttpMethod.POST,
              TRADE_ROUTES_PATH + "/flight/history/{id}/delete",
              "exchange.traderoutes.fly"),
          route(
              HttpMethod.POST, TRADE_ROUTES_PATH + "/jobs/open-saved", "exchange.traderoutes.plan"),
          route(
              HttpMethod.POST,
              TRADE_ROUTES_PATH + "/jobs/open-shared",
              "exchange.traderoutes.plan"),
          route(HttpMethod.POST, TRADE_ROUTES_PATH + "/jobs/replan", "exchange.traderoutes.plan"),
          route(HttpMethod.POST, TRADE_ROUTES_PATH + "/jobs/optimise", "exchange.traderoutes.plan"),
          route(
              HttpMethod.POST, TRADE_ROUTES_PATH + "/jobs/candidates", "exchange.traderoutes.plan"),
          route(
              HttpMethod.POST,
              TRADE_ROUTES_PATH + "/jobs/alternatives",
              "exchange.traderoutes.plan"),
          route(HttpMethod.GET, TRADE_ROUTES_PATH + "/stop-ratings", "exchange.stopratings.read"),
          route(
              HttpMethod.GET,
              TRADE_ROUTES_PATH + "/stop-ratings/mine",
              "exchange.stopratings.read"),
          write(
              HttpMethod.POST,
              TRADE_ROUTES_PATH + "/stop-ratings/reports",
              "exchange.stopratings.write"),
          write(
              HttpMethod.POST,
              TRADE_ROUTES_PATH + "/stop-ratings/reports/{id}/delete",
              "exchange.stopratings.write"));

  /** The bank route family as a pattern, matched against the decoded path segments. */
  private static final PathPattern BANK_FAMILY =
      PathPatternParser.defaultInstance.parse(BANK_PATH + "/**");

  /** The job-order route family as a pattern, matched against the decoded path segments. */
  private static final PathPattern JOB_ORDER_FAMILY =
      PathPatternParser.defaultInstance.parse(JOB_ORDERS_PATH + "/**");

  /** The trade-route family as a pattern, matched against the decoded path segments. */
  private static final PathPattern TRADE_ROUTE_FAMILY =
      PathPatternParser.defaultInstance.parse(TRADE_ROUTES_PATH + "/**");

  /** Not instantiable. */
  private ExchangeRoutes() {}

  /**
   * Finds the route a request targets.
   *
   * @param method the HTTP method
   * @param path the request path
   * @return the route, or empty when the exchange has no such route
   */
  public static @NotNull Optional<Route> find(@NotNull String method, @NotNull String path) {
    PathContainer container = PathContainer.parsePath(path);
    return ROUTES.stream()
        .filter(route -> route.method().matches(method) && route.pattern().matches(container))
        .findFirst();
  }

  /**
   * Tells whether a request reads a catalogue domain, its entry point or one of its pages.
   *
   * @param method the HTTP method
   * @param path the request path
   * @return {@code true} when the matched route serves a catalogue domain
   */
  public static boolean isCatalog(@NotNull String method, @NotNull String path) {
    return find(method, path).map(Route::catalogDomain).isPresent();
  }

  /**
   * Tells whether a request path belongs to the bank route family, judged on the decoded segments
   * as {@link #find} matches them, so a percent-encoded spelling is in the family too.
   *
   * @param path the raw request path
   * @return {@code true} for {@link #BANK_PATH} and every path below it
   */
  public static boolean isBank(@NotNull String path) {
    return BANK_FAMILY.matches(PathContainer.parsePath(path));
  }

  /**
   * Tells whether a request path belongs to the job-order route family, judged on the decoded
   * segments as {@link #find} matches them, so a percent-encoded spelling is in the family too.
   *
   * @param path the raw request path
   * @return {@code true} for {@link #JOB_ORDERS_PATH} and every path below it
   */
  public static boolean isJobOrder(@NotNull String path) {
    return JOB_ORDER_FAMILY.matches(PathContainer.parsePath(path));
  }

  /**
   * Tells whether a request path belongs to the trade-route family, judged on the decoded segments
   * as {@link #find} matches them, so a percent-encoded spelling is in the family too.
   *
   * @param path the raw request path
   * @return {@code true} for {@link #TRADE_ROUTES_PATH} and every path below it
   */
  public static boolean isTradeRoute(@NotNull String path) {
    return TRADE_ROUTE_FAMILY.matches(PathContainer.parsePath(path));
  }

  /**
   * Returns the read scope a {@code catalog/resolve} kind needs.
   *
   * @param kind the request's {@code kind}, as sent
   * @return the scope, or {@code null} for a missing or unknown kind, which the schema refuses
   */
  public static @Nullable String resolveScope(@Nullable String kind) {
    return kind == null ? null : RESOLVE_KIND_SCOPES.get(kind);
  }

  /**
   * Builds one route that reads.
   *
   * @param method the method
   * @param path the path pattern
   * @param capability the capability it needs
   * @return the route
   */
  private static @NotNull Route route(
      @NotNull HttpMethod method, @NotNull String path, @NotNull String capability) {
    return new Route(
        method,
        PathPatternParser.defaultInstance.parse(path),
        capability,
        null,
        false,
        null,
        false,
        false);
  }

  /**
   * Builds one read that takes part in the catalogue scope transition (REQ-CATX-028).
   *
   * @param method the method
   * @param path the path pattern
   * @param capability the catalogue domain's read scope, or {@link #PER_KIND}
   * @return the route
   */
  private static @NotNull Route transition(
      @NotNull HttpMethod method, @NotNull String path, @NotNull String capability) {
    return new Route(
        method,
        PathPatternParser.defaultInstance.parse(path),
        capability,
        null,
        false,
        null,
        false,
        true);
  }

  /**
   * Builds one catalogue read, which only the catalogue limits apply to (REQ-CATX-014).
   *
   * @param path the path pattern
   * @param capability the domain's read capability
   * @param domain the domain's name in the catalogue limits
   * @param page whether the route reads a snapshot page, which counts as a transfer
   * @return the route
   */
  private static @NotNull Route catalog(
      @NotNull String path, @NotNull String capability, @NotNull String domain, boolean page) {
    return new Route(
        HttpMethod.GET,
        PathPatternParser.defaultInstance.parse(path),
        capability,
        null,
        false,
        domain,
        page,
        false);
  }

  /**
   * Builds one route that writes, and so counts against the daily quota.
   *
   * @param method the method
   * @param path the path pattern
   * @param capability the capability it needs
   * @return the route
   */
  private static @NotNull Route write(
      @NotNull HttpMethod method, @NotNull String path, @NotNull String capability) {
    return new Route(
        method,
        PathPatternParser.defaultInstance.parse(path),
        capability,
        null,
        true,
        null,
        false,
        false);
  }

  /**
   * One authenticated exchange route.
   *
   * @param method the method
   * @param pattern the path pattern
   * @param capability the capability it needs, or {@link #PER_KIND}
   * @param otherCapability a second capability that admits the route as well, or {@code null}; the
   *     backend then answers by the one held
   * @param write whether the route writes, and so counts against the daily quota
   * @param catalogDomain the catalogue domain a catalogue read serves, or {@code null} for every
   *     other route; a catalogue read is limited by the catalogue limits alone (REQ-CATX-014)
   * @param catalogPage whether the route reads a catalogue snapshot page
   * @param scopeTransition whether any other usable capability admits the route until the end of
   *     the catalogue scope transition (REQ-CATX-028)
   */
  public record Route(
      @NotNull HttpMethod method,
      @NotNull PathPattern pattern,
      @NotNull String capability,
      @Nullable String otherCapability,
      boolean write,
      @Nullable String catalogDomain,
      boolean catalogPage,
      boolean scopeTransition) {

    /** The path below which a direct {@code POST} starts a trade-route job. */
    static final String TRADE_ROUTE_JOBS = TRADE_ROUTES_PATH + "/jobs/";

    /** The account check's path, which has its own hourly limit. */
    static final String ACCOUNT_CHECK = "/exchange/v1/me/account-check";

    /**
     * Lets a second capability admit the route as well.
     *
     * @param other the second capability
     * @return the same route for either capability
     */
    private @NotNull Route orWith(@NotNull String other) {
      return new Route(
          method, pattern, capability, other, write, catalogDomain, catalogPage, scopeTransition);
    }

    /**
     * Whether this is the account check.
     *
     * @return {@code true} for {@code POST /exchange/v1/me/account-check}
     */
    public boolean accountCheck() {
      return ACCOUNT_CHECK.equals(pattern.getPatternString());
    }

    /**
     * Whether this route starts a trade-route job, which counts against the daily job cap
     * (REQ-TXCH-009): every {@code POST} below the jobs that names no job.
     *
     * @return {@code true} for a job start
     */
    public boolean startsTradeRouteJob() {
      String path = pattern.getPatternString();
      return HttpMethod.POST.equals(method)
          && path.startsWith(TRADE_ROUTE_JOBS)
          && path.indexOf('{') < 0;
    }

    /**
     * Returns the snapshot version a request of this catalogue page route names.
     *
     * @param path the request path the route matched
     * @return the version, or {@code null} for another route or a malformed version
     */
    public @Nullable String catalogVersion(@NotNull String path) {
      return pageVariable(path, VERSION_VARIABLE, CATALOG_VERSION);
    }

    /**
     * Returns the page number a request of this catalogue page route names.
     *
     * @param path the request path the route matched
     * @return the page number, or {@code null} for another route or a malformed page number
     */
    public @Nullable String catalogPageNumber(@NotNull String path) {
      return pageVariable(path, PAGE_VARIABLE, CATALOG_PAGE_NUMBER);
    }

    /**
     * Returns a well-formed path variable of a catalogue page route.
     *
     * @param path the request path the route matched
     * @param variable the variable's name
     * @param format the variable's format
     * @return the value, or {@code null} for another route or a value of another format
     */
    private @Nullable String pageVariable(
        @NotNull String path, @NotNull String variable, @NotNull Pattern format) {
      if (!catalogPage) {
        return null;
      }
      PathPattern.PathMatchInfo match = pattern.matchAndExtract(PathContainer.parsePath(path));
      String value = match == null ? null : match.getUriVariables().get(variable);
      return value != null && format.matcher(value).matches() ? value : null;
    }

    /**
     * Returns the route's bounded template for logs.
     *
     * @return the method and the path pattern, such as {@code GET /exchange/v1/me/stock}
     */
    public @NotNull String template() {
      return method.name() + " " + pattern.getPatternString();
    }

    /**
     * Whether a set of capabilities admits this route.
     *
     * @param granted the capabilities both the token and the registry hold
     * @return {@code true} when one of the route's capabilities is among them; for {@link
     *     #PER_KIND} when the scope of some kind is, the controller then checks the request's own
     *     kind
     */
    public boolean admits(@Nullable Set<String> granted) {
      if (granted == null || granted.isEmpty()) {
        return false;
      }
      if (PER_KIND.equals(capability)) {
        return RESOLVE_KIND_SCOPES.values().stream().anyMatch(granted::contains);
      }
      return granted.contains(capability)
          || (otherCapability != null && granted.contains(otherCapability));
    }
  }
}
