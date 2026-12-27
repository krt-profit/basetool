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

package de.greluc.krt.profit.basetool.testsupport.web;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The frontend's page routes in one catalogue, shared by the E2E page sweeps and the {@code
 * PageRouteCatalogueTest} gate.
 *
 * <p>The gate fails when a dispatcher mapping is in neither {@link #PAGES} nor {@link #NOT_PAGES},
 * using {@link EndpointEnumeration}. Whether a listed route actually renders an app shell is
 * decided at sweep time, not here.
 */
public final class FrontendPageRoutes {

  /** Not instantiable: this is a catalogue, not a collaborator. */
  private FrontendPageRoutes() {
    throw new AssertionError("no instances");
  }

  /**
   * Every route without a path variable that the frontend answers with a page, ordered as a reader
   * walks the app: member surface, administration, legal pages.
   */
  public static final @Unmodifiable List<String> PAGES =
      List.of(
          "/",
          "/missions",
          "/missions/new",
          "/mission-templates",
          "/operations",
          "/orders",
          "/orders/create",
          "/orders/material-demand",
          "/refinery-orders",
          "/refinery-orders/create",
          "/inventory",
          "/inventory/all",
          "/inventory/my",
          "/inventory/input",
          "/inventory/stock-levels",
          "/bank",
          "/bank/requests",
          "/bank/grants",
          "/bank/manage",
          "/org-unit-bank",
          "/materialboerse",
          "/supply/needs",
          "/supply/donations/mine",
          "/supply/donations/incoming",
          "/supply/stats",
          "/purchasing/deals",
          "/purchasing/partners",
          "/purchasing/delegates",
          "/purchasing/report",
          "/materials",
          "/materials/overview",
          "/materials/profit-calculation",
          "/hangar",
          "/hangar/squadron",
          "/ship-data",
          "/starmap",
          "/trade-routes",
          "/trade-routes/routes",
          "/trade-routes/ratings",
          "/blueprint-overview",
          "/personal-inventory",
          "/personal-inventory/blueprints",
          "/reputation",
          "/reputation/unit",
          "/notifications",
          "/sc-links",
          "/profile",
          "/connected-apps",
          "/connected-apps/confirm",
          "/admin/audit-log",
          "/admin/deletion-requests",
          "/admin/person-search",
          "/admin",
          "/admin/bank",
          "/admin/settings/danger-zone",
          "/admin/settings/patch-change",
          "/admin/bank-audit",
          "/admin/supply",
          "/admin/purchasing",
          "/admin/sync-reports",
          "/admin/sync-reports/uex",
          "/admin/sync-reports/scwiki",
          "/admin/sync-reports/rsi",
          "/admin/loaner-matrix",
          "/admin/loaner-matrix/texts",
          "/admin/loaner-matrix/pairs",
          "/admin/terms",
          "/members",
          "/admin/settings",
          "/admin/locations",
          "/admin/blueprints",
          "/admin/default-blueprints",
          "/admin/discord-registrations",
          "/admin/exchange-clients",
          "/admin/material-aliases",
          "/admin/materials",
          "/admin/mission-data",
          "/admin/notification-rules",
          "/admin/org-structure",
          "/admin/org-structure/squadrons",
          "/admin/announcement",
          "/admin/personal-inventory",
          "/admin/personal-blueprints",
          "/admin/blueprint-alias-reviews",
          "/admin/quality-tiers",
          "/admin/special-commands",
          "/admin/uex-data",
          "/organisation/leitung",
          "/pending-approval",
          "/home-location",
          "/admin/p4k-import",
          "/admin/p4k-corrections",
          "/admin/starmap",
          "/admin/items",
          "/admin/shops",
          "/admin/factions",
          "/admin/trade-routes",
          "/admin/loadout-reports",
          "/impressum",
          "/licenses",
          "/privacy",
          "/terms/accept",
          "/terms");

  /**
   * Routes that are accounted for but are not pages: HTML fragments, JSON read models, the
   * notification SSE stream.
   *
   * <p>Enumerated explicitly, so that together with {@link #PAGES} it must cover every routed
   * endpoint.
   */
  public static final @Unmodifiable List<String> NOT_PAGES =
      List.of(
          "/mission-templates/list",
          "/profile/deletion-request",
          "/profile/notification-preferences",
          "/inventory/all/stack/entries",
          "/inventory/all/game-item-stack/entries",
          "/inventory/my/stack/entries",
          "/inventory/my/game-item-stack/entries",
          "/admin/default-blueprints/search",
          "/admin/settings/patch-change/form",
          "/admin/p4k-import/due",
          "/admin/p4k-import/jobs",
          "/admin/p4k-import/runs",
          "/admin/p4k-import/review-cases",
          "/admin/p4k-import/review-workspace",
          "/admin/p4k-import/resource-groups",
          "/admin/p4k-import/materials",
          "/admin/p4k-corrections/corrections",
          "/admin/p4k-corrections/scmdb",
          "/admin/starmap/objects",
          "/admin/starmap/storage-proposals",
          "/admin/starmap/waiting-places",
          "/admin/items/list",
          "/admin/shops/entries",
          "/admin/shops/terminals",
          "/admin/factions/entries",
          "/admin/factions/uex-factions",
          "/admin/loaner-matrix/ship-types",
          "/admin/loadout-reports/values",
          "/blueprint-overview/owners",
          "/catalog/location-search",
          "/catalog/material-search",
          "/hangar/loadout-counts",
          "/hangar/squadron/loadouts",
          "/inventory/item-search",
          "/inventory/merge-candidates",
          "/inventory/my/entry-ids",
          "/inventory/order-needs",
          "/materialboerse/item-options",
          "/materialboerse/releasable-items",
          "/materialboerse/request-materials",
          "/materials/overview/data",
          "/members/api/search",
          "/missions/template-choices",
          "/notifications/page-items",
          "/notifications/recent",
          "/notifications/unread-count",
          "/quick-access/search",
          "/dashboard/widgets/admin-hub",
          "/dashboard/widgets/assigned-orders",
          "/dashboard/widgets/bank",
          "/dashboard/widgets/bank-requests",
          "/dashboard/widgets/deletion-requests",
          "/dashboard/widgets/discord-registrations",
          "/dashboard/widgets/favourites",
          "/dashboard/widgets/hangar-readiness",
          "/dashboard/widgets/information",
          "/dashboard/widgets/low-stock",
          "/dashboard/widgets/market",
          "/dashboard/widgets/material-demand",
          "/dashboard/widgets/next-mission",
          "/dashboard/widgets/notifications",
          "/dashboard/widgets/open-terms",
          "/dashboard/widgets/orders-to-process",
          "/dashboard/widgets/refinery-ready",
          "/dashboard/widgets/supply-needs",
          "/dashboard/widgets/sync-status",
          "/dashboard/widgets/upcoming-days",
          "/navigation/menu",
          "/start",
          "/navigation/appearance",
          "/orders/item-search",
          "/pending-approval/status",
          "/personal-inventory/blueprints/craftability",
          "/personal-inventory/blueprints/search",
          "/personal-inventory/location-search",
          "/starmap/matches/commodity",
          "/starmap/matches/item",
          "/starmap/matches/stock",
          "/starmap/measurements/drives",
          "/starmap/measurements/ships",
          "/starmap/objects",
          "/starmap/overview",
          "/starmap/places",
          "/starmap/places/shops",
          "/starmap/places/shops/items",
          "/starmap/places/stock",
          "/starmap/places/trade",
          "/starmap/shown",
          "/users/search",
          "/users/search-bank",
          "/notifications/stream");

  /**
   * Subtree roots the catalogue does not enumerate: the {@code /api/**} proxies, {@code
   * manifest.webmanifest}, {@code /csrf}, the error page, the actuator tree and the OAuth2 entry
   * and exit.
   *
   * <p>Matched segment by segment with {@link EndpointEnumeration#isUnder}, never by {@code
   * startsWith}.
   */
  public static final @Unmodifiable List<String> NOT_SWEPT_ROOTS =
      List.of(
          "/api",
          "/csrf",
          "/manifest.webmanifest",
          "/error",
          "/actuator",
          "/oauth2",
          "/login",
          "/logout");

  /**
   * The member-facing slice {@code CorePagesSmokeE2eTest} loads.
   *
   * <p>A subset of {@link #PAGES}, and deliberately a small one: that class is tagged {@code smoke}
   * and is target-agnostic, so it may run against a shared staging deployment as a user who is not
   * an administrator. Every entry must therefore render for an ordinary member.
   */
  public static final @Unmodifiable List<String> CORE_SMOKE =
      List.of(
          "/",
          "/missions",
          "/orders",
          "/refinery-orders",
          "/hangar",
          "/operations",
          "/materials",
          "/materials/overview",
          "/materials/profit-calculation",
          "/ship-data",
          "/blueprint-overview",
          "/sc-links",
          "/notifications",
          "/personal-inventory",
          "/personal-inventory/blueprints",
          "/reputation");

  /**
   * The ADMIN-gated routes {@code AdminPagesSmokeE2eTest} loads; a curated subset of {@link #PAGES}
   * that omits admin pages already driven by a dedicated flow. Every entry must exist in {@link
   * #PAGES}.
   */
  public static final @Unmodifiable List<String> ADMIN_SMOKE =
      List.of(
          "/members",
          "/organisation/leitung",
          "/admin/locations",
          "/admin/material-aliases",
          "/admin/uex-data",
          "/admin/discord-registrations",
          "/admin/sync-reports",
          "/admin/loaner-matrix",
          "/admin/p4k-import",
          "/admin/p4k-corrections",
          "/admin/starmap",
          "/admin/items",
          "/admin/notification-rules",
          "/admin/org-structure",
          "/admin/blueprints",
          "/admin/personal-inventory",
          "/admin/personal-blueprints",
          "/admin/blueprint-alias-reviews",
          "/admin/quality-tiers");

  /**
   * The routes {@code AccessibilitySmokeE2eTest} scans with axe for WCAG A+AA; a small subset of
   * {@link #PAGES}, because a scan is expensive per route.
   */
  public static final @Unmodifiable List<String> A11Y_SMOKE =
      List.of("/", "/missions", "/orders", "/refinery-orders", "/hangar", "/inventory/my");

  /**
   * The list routes that own a {@code /{id}} detail view; the touch sweep reports, without failing,
   * when one of them renders no row.
   */
  public static final @Unmodifiable Set<String> DETAIL_LIST_PAGES =
      Set.of("/missions", "/operations", "/orders", "/refinery-orders");

  /**
   * List routes whose detail links leave the list's own path, mapped to the prefix their detail
   * view lives under; the touch sweep otherwise assumes the list's own path.
   *
   * <p>Every key must be in {@link #PAGES} and every value must own a routed {@code /{id}} pattern.
   */
  public static final @Unmodifiable Map<String, String> DETAIL_PREFIX_OVERRIDES =
      Map.of("/admin/special-commands", "/organisation/special-commands");

  /**
   * The path prefix under which a list page's detail links are expected.
   *
   * @param listPath the app-relative path of the list page
   * @return the override from {@link #DETAIL_PREFIX_OVERRIDES} when the list links out of its own
   *     path, otherwise {@code listPath} itself
   */
  public static @NotNull String detailPrefixOf(@NotNull String listPath) {
    return DETAIL_PREFIX_OVERRIDES.getOrDefault(listPath, listPath);
  }
}
