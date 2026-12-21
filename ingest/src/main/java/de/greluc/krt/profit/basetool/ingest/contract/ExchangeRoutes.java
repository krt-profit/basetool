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
import java.util.Optional;
import java.util.Set;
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

  /** Stands for "any granted exchange capability". */
  public static final String ANY = "*";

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

  /** One snapshot page below a catalogue domain's entry point (REQ-CATX-005). */
  public static final String CATALOG_PAGE = "/v/{version}/{page}";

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

  /** Every authenticated exchange route. */
  public static final @Unmodifiable List<Route> ROUTES =
      List.of(
          route(HttpMethod.GET, GATEWAY, CONNECT),
          route(HttpMethod.POST, "/exchange/v1/me/installation", CONNECT),
          route(HttpMethod.POST, "/exchange/v1/me/account-check", CONNECT),
          route(HttpMethod.POST, "/exchange/v1/catalog/resolve", ANY),
          route(HttpMethod.GET, "/exchange/v1/catalog/locations", ANY),
          route(
              HttpMethod.GET,
              GATEWAY + CATALOG_MANUFACTURERS,
              "exchange.catalog.manufacturers.read"),
          route(
              HttpMethod.GET,
              GATEWAY + CATALOG_MANUFACTURERS + CATALOG_PAGE,
              "exchange.catalog.manufacturers.read"),
          route(HttpMethod.GET, GATEWAY + CATALOG_ITEMS, "exchange.catalog.items.read"),
          route(
              HttpMethod.GET,
              GATEWAY + CATALOG_ITEMS + CATALOG_PAGE,
              "exchange.catalog.items.read"),
          route(HttpMethod.GET, GATEWAY + CATALOG_BLUEPRINTS, "exchange.catalog.blueprints.read"),
          route(
              HttpMethod.GET,
              GATEWAY + CATALOG_BLUEPRINTS + CATALOG_PAGE,
              "exchange.catalog.blueprints.read"),
          route(HttpMethod.GET, GATEWAY + CATALOG_COMMODITIES, "exchange.catalog.commodities.read"),
          route(
              HttpMethod.GET,
              GATEWAY + CATALOG_COMMODITIES + CATALOG_PAGE,
              "exchange.catalog.commodities.read"),
          route(
              HttpMethod.GET,
              GATEWAY + CATALOG_BLUEPRINT_POOLS,
              "exchange.catalog.blueprints.read"),
          route(
              HttpMethod.GET,
              GATEWAY + CATALOG_BLUEPRINT_POOLS + CATALOG_PAGE,
              "exchange.catalog.blueprints.read"),
          route(HttpMethod.GET, GATEWAY + CATALOG_CONTRACTS, "exchange.catalog.contracts.read"),
          route(
              HttpMethod.GET,
              GATEWAY + CATALOG_CONTRACTS + CATALOG_PAGE,
              "exchange.catalog.contracts.read"),
          route(
              HttpMethod.GET,
              GATEWAY + CATALOG_CONTRACT_SCENARIOS,
              "exchange.catalog.contracts.read"),
          route(
              HttpMethod.GET,
              GATEWAY + CATALOG_CONTRACT_SCENARIOS + CATALOG_PAGE,
              "exchange.catalog.contracts.read"),
          route(HttpMethod.GET, GATEWAY + CATALOG_FACTIONS, "exchange.catalog.factions.read"),
          route(
              HttpMethod.GET,
              GATEWAY + CATALOG_FACTIONS + CATALOG_PAGE,
              "exchange.catalog.factions.read"),
          route(HttpMethod.GET, GATEWAY + CATALOG_SHIPS, "exchange.catalog.ships.read"),
          route(
              HttpMethod.GET,
              GATEWAY + CATALOG_SHIPS + CATALOG_PAGE,
              "exchange.catalog.ships.read"),
          route(HttpMethod.GET, GATEWAY + CATALOG_LOADOUTS, "exchange.catalog.loadouts.read"),
          route(
              HttpMethod.GET,
              GATEWAY + CATALOG_LOADOUTS + CATALOG_PAGE,
              "exchange.catalog.loadouts.read"),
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
          write(HttpMethod.POST, JOB_ORDERS_PATH + "/{id}/comment", "exchange.joborders.write"));

  /** The bank route family as a pattern, matched against the decoded path segments. */
  private static final PathPattern BANK_FAMILY =
      PathPatternParser.defaultInstance.parse(BANK_PATH + "/**");

  /** The job-order route family as a pattern, matched against the decoded path segments. */
  private static final PathPattern JOB_ORDER_FAMILY =
      PathPatternParser.defaultInstance.parse(JOB_ORDERS_PATH + "/**");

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
   * Builds one route that reads.
   *
   * @param method the method
   * @param path the path pattern
   * @param capability the capability it needs, or {@link #ANY}
   * @return the route
   */
  private static @NotNull Route route(
      @NotNull HttpMethod method, @NotNull String path, @NotNull String capability) {
    return new Route(method, PathPatternParser.defaultInstance.parse(path), capability, false);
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
    return new Route(method, PathPatternParser.defaultInstance.parse(path), capability, true);
  }

  /**
   * One authenticated exchange route.
   *
   * @param method the method
   * @param pattern the path pattern
   * @param capability the capability it needs, or {@link #ANY}
   * @param write whether the route writes, and so counts against the daily quota
   */
  public record Route(
      @NotNull HttpMethod method,
      @NotNull PathPattern pattern,
      @NotNull String capability,
      boolean write) {

    /** The account check's path, which has its own hourly limit. */
    static final String ACCOUNT_CHECK = "/exchange/v1/me/account-check";

    /**
     * Whether this is the account check.
     *
     * @return {@code true} for {@code POST /exchange/v1/me/account-check}
     */
    public boolean accountCheck() {
      return ACCOUNT_CHECK.equals(pattern.getPatternString());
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
     * @return {@code true} when the route's capability is among them, or any is for {@link #ANY}
     */
    public boolean admits(@Nullable Set<String> granted) {
      if (granted == null || granted.isEmpty()) {
        return false;
      }
      return ANY.equals(capability) || granted.contains(capability);
    }
  }
}
