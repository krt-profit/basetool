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

import static de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationEntry.of;
import static de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationTrait.PALETTE_ONLY;

import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationGate;
import de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationGroup;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * The administration zone of the {@link NavigationRegistry} (REQ-UI-026): the admin hub link and
 * the administration groups the drawer shows in admin mode.
 */
final class AdminNavigationGroups {

  private static final String ICON_GEAR = "gear";

  private static final String ICON_DATABASE = "database";

  /** Not instantiable. */
  private AdminNavigationGroups() {}

  /**
   * Builds the admin hub link above the administration groups.
   *
   * @return the hub group, shown to admins only
   */
  @NotNull
  static NavigationGroup hub() {
    return NavigationGroup.of(
            "admin-hub",
            "nav.admin.dashboard",
            ICON_GEAR,
            of("admin.dashboard", "/admin", "nav.admin.dashboard")
                .icon(ICON_GEAR)
                .testId("nav-admin-dashboard"))
        .gate(NavigationGate.anyRole(Roles.ADMIN));
  }

  /**
   * Builds the administration groups in their default order: members, master data and system.
   *
   * @return the groups, each entry gated to admins or catalogue curators
   */
  @NotNull
  static List<NavigationGroup> groups() {
    NavigationGate adminOnly = NavigationGate.anyRole(Roles.ADMIN);
    NavigationGate curator = NavigationGate.anyRole(Roles.ADMIN, Roles.CATALOGUE_CURATOR);
    return List.of(
        NavigationGroup.of(
                "admin-members",
                "nav.admin.group.members",
                NavigationRegistry.ICON_USERS,
                of("admin.members", "/members", "nav.members").keywords("palette.keywords.members"),
                of("admin.orgstructure", "/admin/org-structure", "nav.admin.orgStructure")
                    .testId("nav-admin-org-structure"),
                of("admin.privacy", "/admin/person-search", "nav.admin.privacy")
                    .testId("nav-admin-person-search"),
                of("admin.loadoutreports", "/admin/loadout-reports", "admin.loadoutReports.title")
                    .testId("nav-admin-loadout-reports"),
                of("admin.members.list", "/members", "nav.admin.tab.members").with(PALETTE_ONLY),
                of(
                        "admin.discordregistrations",
                        "/admin/discord-registrations",
                        "nav.admin.discordRegistrations")
                    .with(PALETTE_ONLY),
                of("admin.terms", "/admin/terms", "nav.admin.terms").with(PALETTE_ONLY),
                of(
                        "admin.orgstructure.structure",
                        "/admin/org-structure",
                        "nav.admin.tab.structure")
                    .with(PALETTE_ONLY),
                of(
                        "admin.squadrons",
                        "/admin/org-structure/squadrons",
                        "admin.mission_data.squadrons")
                    .with(PALETTE_ONLY),
                of("admin.specialcommands", "/admin/special-commands", "nav.admin.specialcommands")
                    .with(PALETTE_ONLY),
                of("admin.personsearch", "/admin/person-search", "nav.admin.personSearch")
                    .with(PALETTE_ONLY),
                of(
                        "admin.deletionrequests",
                        "/admin/deletion-requests",
                        "nav.admin.deletionRequests")
                    .with(PALETTE_ONLY))
            .gate(adminOnly)
            .startCollapsed(),
        NavigationGroup.of(
                "admin-masterdata",
                "nav.admin.group.masterdata",
                ICON_DATABASE,
                of("admin.missiondata", "/admin/mission-data", "nav.mission_data").gate(adminOnly),
                of("admin.locations", "/admin/locations", "nav.locations").gate(curator),
                of("admin.shipdata", "/ship-data", "nav.hangar_data").gate(curator),
                of("admin.loanermatrix", "/admin/loaner-matrix", "nav.admin.loanerMatrix")
                    .keywords("palette.keywords.loanerMatrix")
                    .testId("nav-admin-loaner-matrix")
                    .gate(adminOnly),
                of("admin.materials", "/admin/materials", "nav.admin.materials").gate(curator),
                of("admin.blueprints", "/admin/blueprints", "nav.admin.blueprints").gate(adminOnly),
                of("admin.dataimports", "/admin/p4k-import", "nav.admin.dataImports").gate(curator),
                of("admin.uex", "/admin/uex-data", "nav.admin.uex")
                    .with(PALETTE_ONLY)
                    .gate(adminOnly),
                of("admin.materialaliases", "/admin/material-aliases", "nav.admin.materialAliases")
                    .with(PALETTE_ONLY)
                    .gate(adminOnly),
                of("admin.qualitytiers", "/admin/quality-tiers", "nav.admin.qualityTiers")
                    .testId("nav-admin-quality-tiers")
                    .with(PALETTE_ONLY)
                    .gate(adminOnly),
                of(
                        "admin.defaultblueprints",
                        "/admin/default-blueprints",
                        "nav.admin.defaultBlueprints")
                    .with(PALETTE_ONLY)
                    .gate(adminOnly),
                of(
                        "admin.blueprintaliases",
                        "/admin/blueprint-alias-reviews",
                        "admin.blueprintAliases.title")
                    .with(PALETTE_ONLY)
                    .gate(adminOnly),
                of("admin.p4kimport", "/admin/p4k-import", "nav.admin.p4kImport")
                    .with(PALETTE_ONLY)
                    .gate(curator),
                of("admin.p4kcorrections", "/admin/p4k-corrections", "nav.admin.p4kCorrections")
                    .with(PALETTE_ONLY)
                    .gate(curator),
                of("admin.starmap", "/admin/starmap", "nav.admin.starmap")
                    .with(PALETTE_ONLY)
                    .gate(curator),
                of("admin.items", "/admin/items", "nav.admin.items")
                    .with(PALETTE_ONLY)
                    .gate(curator),
                of("admin.shops", "/admin/shops", "nav.admin.shops")
                    .with(PALETTE_ONLY)
                    .gate(curator),
                of("admin.factions", "/admin/factions", "nav.admin.factions")
                    .with(PALETTE_ONLY)
                    .gate(curator),
                of("admin.syncreports", "/admin/sync-reports", "nav.admin.syncReports")
                    .with(PALETTE_ONLY)
                    .gate(adminOnly),
                of("admin.syncreports.uex", "/admin/sync-reports/uex", "palette.page.syncUex")
                    .keywords("palette.keywords.syncReports")
                    .with(PALETTE_ONLY)
                    .gate(adminOnly),
                of(
                        "admin.syncreports.scwiki",
                        "/admin/sync-reports/scwiki",
                        "palette.page.syncScWiki")
                    .keywords("palette.keywords.syncReports")
                    .with(PALETTE_ONLY)
                    .gate(adminOnly),
                of("admin.syncreports.rsi", "/admin/sync-reports/rsi", "palette.page.syncRsi")
                    .keywords("palette.keywords.syncReports")
                    .with(PALETTE_ONLY)
                    .gate(adminOnly))
            .startCollapsed(),
        NavigationGroup.of(
                "admin-operations",
                "nav.admin.group.system",
                ICON_GEAR,
                of("admin.auditlog", "/admin/audit-log", "nav.admin.auditLog")
                    .keywords("palette.keywords.auditLog")
                    .testId("nav-admin-audit-log"),
                of("admin.settings", "/admin/settings", "nav.admin.settings")
                    .keywords("palette.keywords.settings"),
                of("admin.exchangeclients", "/admin/exchange-clients", "nav.admin.exchangeClients")
                    .testId("nav-admin-exchange-clients"),
                of(
                    "admin.notificationrules",
                    "/admin/notification-rules",
                    "nav.admin.notificationRules"),
                of("admin.settings.general", "/admin/settings", "nav.admin.tab.general")
                    .with(PALETTE_ONLY),
                of("admin.supply", "/admin/supply", "nav.admin.supply")
                    .testId("nav-admin-supply")
                    .with(PALETTE_ONLY),
                of("admin.purchasing", "/admin/purchasing", "nav.admin.purchasing")
                    .testId("nav-admin-purchasing")
                    .with(PALETTE_ONLY),
                of("admin.traderoutes", "/admin/trade-routes", "nav.admin.tradeRoutes")
                    .testId("nav-admin-trade-routes")
                    .with(PALETTE_ONLY),
                of("admin.dangerzone", "/admin/settings/danger-zone", "nav.admin.tab.dangerZone")
                    .with(PALETTE_ONLY))
            .gate(adminOnly)
            .startCollapsed());
  }
}
