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

package de.greluc.krt.profit.basetool.frontend.navigation.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationAccess;
import de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationEntry;
import de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationFlag;
import de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationGroup;
import de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationMode;
import de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationTab;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link NavigationRegistry}: stable, well-formed and unique entry keys. */
class NavigationRegistryTest {

  private final NavigationRegistry registry = new NavigationRegistry();

  /** Every entry key follows the documented format: lower-case dot-separated segments. */
  @Test
  void everyKeyFollowsTheFormat() {
    assertThat(registry.entries())
        .isNotEmpty()
        .allSatisfy(
            entry -> assertThat(NavigationEntry.isValidKey(entry.key())).as(entry.key()).isTrue());
  }

  /** The format refuses upper case, hyphens, a single segment, empty segments and long keys. */
  @Test
  void theFormatRefusesMalformedKeys() {
    assertThat(NavigationEntry.isValidKey("missions.list")).isTrue();
    assertThat(NavigationEntry.isValidKey("admin.syncreports.uex")).isTrue();
    assertThat(NavigationEntry.isValidKey("missions")).isFalse();
    assertThat(NavigationEntry.isValidKey("Missions.list")).isFalse();
    assertThat(NavigationEntry.isValidKey("missions-list.x")).isFalse();
    assertThat(NavigationEntry.isValidKey("missions..list")).isFalse();
    assertThat(NavigationEntry.isValidKey("1missions.list")).isFalse();
    assertThat(NavigationEntry.isValidKey("a." + "b".repeat(63))).isFalse();
  }

  /** No two entries share a key, so a stored key names exactly one entry. */
  @Test
  void keysAreUnique() {
    List<String> keys = registry.entries().stream().map(NavigationEntry::key).toList();

    assertThat(keys).doesNotHaveDuplicates();
  }

  /** Whatever a member's roles, no page of the route tool shows while the tool is off. */
  @Test
  void thePagesOfTheRouteToolShowOnlyWhileItIsOn() {
    List<NavigationEntry> pages =
        registry.entries().stream()
            .filter(entry -> entry.href().startsWith("/trade-routes"))
            .toList();
    Set<String> roles = Set.of(Roles.KRT_MEMBER, Roles.ADMIN);
    NavigationAccess off = new NavigationAccess(roles, Set.of());
    NavigationAccess on = new NavigationAccess(roles, Set.of(NavigationFlag.TRADE_ROUTES));

    assertThat(pages)
        .isNotEmpty()
        .allSatisfy(entry -> {
          assertThat(entry.gate().permits(off)).as(entry.key()).isFalse();
          assertThat(entry.gate().permits(on)).as(entry.key()).isTrue();
        });
  }

  /** Every group key is unique as well, since the drawer remembers groups by it. */
  @Test
  void groupKeysAreUnique() {
    List<String> keys = registry.groups().stream().map(NavigationGroup::key).toList();

    assertThat(keys).doesNotHaveDuplicates().contains("operations", "personal", "admin-operations");
  }

  /** Each mode's default tab-bar slots name registered entries of that mode's tabbable set. */
  @Test
  void theDefaultSlotsNameTabbableEntriesOfTheirMode() {
    for (NavigationMode mode : NavigationMode.values()) {
      assertThat(registry.defaultTabs(mode)).hasSize(3);
      assertThat(registry.defaultTabs(mode))
          .flatExtracting(NavigationTab::entryKeys)
          .allSatisfy(key ->
              assertThat(registry.tabbable(mode))
                  .extracting(NavigationEntry::key)
                  .as(key)
                  .contains(key));
    }
    assertThat(registry.defaultTabs(NavigationMode.MEMBER).get(2).entryKeys())
        .containsExactly("orders.list");
    assertThat(registry.defaultTabs(NavigationMode.ADMIN))
        .extracting(tab -> tab.entryKeys().getFirst())
        .containsExactly("admin.dashboard", "admin.members", "admin.auditlog");
  }

  /** The tabbable entries are the pages of the mode, the personal pages and the admin hub. */
  @Test
  void theTabbableEntriesSplitByMode() {
    assertThat(registry.tabbable(NavigationMode.MEMBER))
        .extracting(NavigationEntry::key)
        .contains("missions.list", "storage.levels", "personal.profile")
        .doesNotContain("admin.dashboard", "notifications.list", "public.home");
    assertThat(registry.tabbable(NavigationMode.ADMIN))
        .extracting(NavigationEntry::key)
        .contains("admin.dashboard", "admin.auditlog")
        .doesNotContain("missions.list");
  }

  /** An entry shows its own icon, else its group's. */
  @Test
  void anEntryTakesItsGroupIconWhenItHasNone() {
    assertThat(registry.iconOf(registry.entry("admin.dashboard").orElseThrow())).isEqualTo("gear");
    assertThat(registry.iconOf(registry.entry("admin.members").orElseThrow())).isEqualTo("users");
  }

  /** Admin mode has the hub and exactly 14 menu links in three groups that start collapsed. */
  @Test
  void adminModeHasFourteenLinksInThreeCollapsedGroups() {
    assertThat(registry.admin())
        .extracting(NavigationGroup::key)
        .containsExactly("admin-members", "admin-masterdata", "admin-operations");
    assertThat(registry.admin()).allSatisfy(group -> assertThat(group.collapsed()).isTrue());
    assertThat(registry.admin().stream().flatMap(group -> group.entries().stream()))
        .filteredOn(entry -> !entry.paletteOnly())
        .hasSize(14);
    assertThat(registry.adminTop().entries())
        .extracting(NavigationEntry::href)
        .containsExactly("/admin");
  }

  /** Every tab bar names registered, quick-access-only or linked entries, and no key twice. */
  @Test
  void pageTabsNameRegisteredEntries() {
    assertThat(registry.pageTabs())
        .flatExtracting(tabs -> tabs.entryKeys())
        .doesNotHaveDuplicates()
        .allSatisfy(key -> assertThat(registry.entry(key)).as(key).isPresent());
  }

  /** The member default is four task groups plus bank and the quick-access-only resources. */
  @Test
  void theMemberDefaultIsFourTaskGroupsAndBank() {
    assertThat(registry.main())
        .extracting(NavigationGroup::key)
        .containsExactly("operations", "logistics", "trade", "unit", "bank", "resources");
    assertThat(registry.main().stream().flatMap(group -> group.entries().stream()))
        .filteredOn(entry -> !entry.paletteOnly())
        .extracting(NavigationEntry::href)
        .containsExactlyInAnyOrder(
            "/missions",
            "/hangar",
            "/starmap",
            "/inventory",
            "/refinery-orders",
            "/orders",
            "/materials",
            "/trade-routes",
            "/trade-routes/ratings",
            "/materialboerse",
            "/supply/needs",
            "/purchasing/deals",
            "/org-unit-bank",
            "/bank");
  }

  /** Every URL the former member drawer linked still opens a registered entry's page. */
  @Test
  void everyFormerMemberUrlStillHasAnEntry() {
    List<String> former =
        List.of(
            "/missions",
            "/operations",
            "/hangar",
            "/hangar/squadron",
            "/ship-data",
            "/inventory",
            "/inventory?storage=my",
            "/inventory?storage=all",
            "/inventory/stock-levels",
            "/materialboerse",
            "/refinery-orders",
            "/orders",
            "/orders/material-demand",
            "/blueprint-overview",
            "/materials",
            "/materials/overview",
            "/materials/profit-calculation",
            "/supply/needs",
            "/supply/donations/mine",
            "/purchasing/deals",
            "/organisation/leitung",
            "/org-unit-bank",
            "/bank",
            "/bank/manage",
            "/bank/grants",
            "/bank/requests",
            "/sc-links",
            "/personal-inventory",
            "/personal-inventory/blueprints",
            "/profile",
            "/connected-apps",
            "/notifications");

    assertThat(registry.entries()).extracting(NavigationEntry::href).containsAll(former);
  }

  /** A key lookup finds the entry with its path; an unknown key finds nothing. */
  @Test
  void looksEntriesUpByKey() {
    assertThat(registry.entry("missions.list")).map(NavigationEntry::href).contains("/missions");
    assertThat(registry.entry("storage.my"))
        .map(NavigationEntry::href)
        .contains("/inventory?storage=my");
    assertThat(registry.entry("nope.nope")).isEmpty();
  }

  /** Only menu links of a member or administration group can be hidden. */
  @Test
  void onlyMenuLinksAreHideable() {
    assertThat(registry.hideable("missions.list")).isPresent();
    assertThat(registry.hideable("admin.members")).isPresent();
    assertThat(registry.hideable("operations.list")).as("a tab").isEmpty();
    assertThat(registry.hideable("storage.my")).as("a view").isEmpty();
    assertThat(registry.hideable("personal.profile")).as("a personal page").isEmpty();
    assertThat(registry.hideable("home.dashboard")).as("home").isEmpty();
    assertThat(registry.hideable("future.page")).isEmpty();
  }

  /** A hidden page takes its tab bar and its views along; pages of other bars stay. */
  @Test
  void aHiddenPageTakesItsTabsAndViewsAlong() {
    assertThat(registry.familyOf(Set.of("missions.list")))
        .containsExactlyInAnyOrder("missions.list", "operations.list", "missions.templates");
    assertThat(registry.familyOf(Set.of("storage.overview")))
        .containsExactlyInAnyOrder(
            "storage.overview", "storage.levels", "storage.my", "storage.all");
    assertThat(registry.familyOf(Set.of("hangar.overview")))
        .containsExactlyInAnyOrder("hangar.overview", "hangar.catalog", "hangar.unit");
    assertThat(registry.familyOf(Set.of("bank.dashboard")))
        .contains("bank.manage", "bank.grants", "bank.requests");
    assertThat(registry.familyOf(Set.of("orders.list"))).contains("orders.demand");
    assertThat(registry.familyOf(Set.of("future.page"))).isEmpty();
  }

  /** An administration page and a member page that open the same path do not share a family. */
  @Test
  void theAdministrationAndTheMemberZoneKeepApart() {
    assertThat(registry.familyOf(Set.of("admin.shipdata"))).containsExactly("admin.shipdata");
    assertThat(registry.familyOf(Set.of("admin.dataimports")))
        .contains("admin.p4kimport", "admin.syncreports", "admin.syncreports.uex");
  }

  /** The supply and purchasing tabs the page shows by data are registered, so they have a key. */
  @Test
  void theDataDependentTabsHaveStableKeys() {
    assertThat(registry.starrable("supply.incoming"))
        .map(NavigationEntry::href)
        .contains("/supply/donations/incoming");
    assertThat(registry.starrable("supply.stats"))
        .map(NavigationEntry::href)
        .contains("/supply/stats");
    assertThat(registry.starrable("purchasing.partners"))
        .map(NavigationEntry::href)
        .contains("/purchasing/partners");
    assertThat(registry.starrable("purchasing.delegates"))
        .map(NavigationEntry::href)
        .contains("/purchasing/delegates");
    assertThat(registry.starrable("purchasing.report"))
        .map(NavigationEntry::href)
        .contains("/purchasing/report");
    assertThat(registry.familyOf(Set.of("supply.needs")))
        .contains("supply.incoming", "supply.stats", "purchasing.partners", "purchasing.report");
  }
}
