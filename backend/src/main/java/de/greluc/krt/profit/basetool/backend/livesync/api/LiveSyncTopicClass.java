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

package de.greluc.krt.profit.basetool.backend.livesync.api;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The rooms the backend itself publishes into after a committed write, and the sections each may
 * carry (ADR-0274).
 *
 * <p>Every constant must name a room the frontend's {@code LiveSyncTopicClass} also knows, with the
 * same prefix, arity and section keys; {@code LiveSyncTopicRegistryParityTest} enforces that. A
 * room only this side knows is a room whose frames the browser clips away on arrival.
 */
@RequiredArgsConstructor
public enum LiveSyncTopicClass {

  /**
   * Global shared-Lager room: one opaque key, because every viewer re-reads its own scoped view.
   */
  INVENTORY_ALL("inventory", false, "inventory_all"),

  /**
   * Shared member-readable catalogue enrichment and reference-data room: the backend pokes {@code
   * catalogue} after a committed source write and {@code loaners} after a change of what grants
   * what (REQ-ADMIN-001).
   */
  CATALOGUE("catalogue", false, "catalogue"),

  /**
   * Publishes catalogue, P4K, blueprint alias review and loaner matrix changes to administrators.
   */
  CATALOGUE_ADMIN("catalogue-admin", false, "catalogue_admin"),

  /** A job-order detail page, keyed by the order identity. */
  ORDER("order", true, "order_detail"),

  /** The shared order queue and cross-order demand views. */
  ORDERS_QUEUE("orders", false, "orders_queue"),

  /** Shared supply needs, personal donations and aggregate statistics. */
  SUPPLY_NEEDS("supply-needs", false, "supply_needs"),

  /** Incoming donations of one receiving org unit. */
  SUPPLY_DONATIONS("supply-donations", true, "supply_donations"),

  /** Shared purchasing-deal views. */
  PURCHASING_DEALS("purchasing-deals", false, "purchasing_deals"),

  /**
   * A member's own hangar, keyed by the member's id; an administrator may listen too, so {@code
   * loadouts} says that a loadout changed and never that a note did (REQ-LOADOUT-048).
   */
  HANGAR_OWN("hangar", true, "hangar_own"),

  /** One org unit's hangar overview, keyed by the unit's id (ADR-0260). */
  HANGAR_UNIT("hangar-unit", true, "hangar_unit"),

  /**
   * The hangar overview across every unit the viewer can see: one opaque key that every ship change
   * pokes, because each viewer re-reads its own scoped view (ADR-0260).
   */
  HANGAR_UNITS("hangar-units", false, "hangar_units"),

  /** A member's own blueprints, keyed by the member's id. */
  BLUEPRINTS_OWN("blueprints", true, "blueprints_own"),

  /**
   * A member's own standings, keyed by the member's id; the backend pokes it when a patch change
   * clears the member's standings (REQ-PATCH-019).
   */
  REPUTATION_OWN("reputation", true, "reputation_own"),

  /**
   * The reputation overview across every unit the viewer can see: one opaque key that every
   * standing change pokes, because each viewer re-reads its own scoped view (REQ-REP-007).
   */
  REPUTATION_UNITS("reputation-units", false, "reputation_units"),

  /** A member's own loadouts, keyed by the member's id (REQ-LOADOUT-048). */
  LOADOUTS_OWN("loadouts", true, "loadouts_own"),

  /**
   * A shared loadout, keyed by the share's own id, which is random, never the code and told only by
   * a read with it; the backend pokes {@code share} when the loadout reads differently or its share
   * ended (REQ-LOADOUT-048).
   */
  LOADOUT_SHARE("loadout-share", true, "loadout_share"),

  /**
   * Global admin room of the page „Loadout-Meldungen": the backend pokes {@code bans} when a
   * sharing ban changed and {@code reports} when a report or a reported loadout did; only
   * administrators may listen (REQ-LOADOUT-048).
   */
  LOADOUT_ADMIN("loadout-admin", false, "loadout_admin"),

  /** The template list of one manageable org unit. */
  MISSION_TEMPLATES("mission-templates", true, "mission_templates"),

  /**
   * A mission's detail page, keyed by the mission's id; the backend pokes {@code crew} when a ship
   * left one of its units (REQ-HANGAR-006) and {@code finance} when a patch change wiped stock
   * earmarked to it (REQ-PATCH-013).
   */
  MISSION("mission", true, "mission"),

  /**
   * An operation's detail page, keyed by the operation's id; the backend pokes {@code missions}
   * when the trade routes of one of its missions changed (REQ-TRADE-185).
   */
  OPERATION("operation", true, "operation"),

  /**
   * The loadouts of a mission's ships, keyed by the mission's id; only its managers, registered
   * participants and administrators may listen, until it ends (REQ-LOADOUT-048).
   */
  MISSION_LOADOUTS("mission-loadouts", true, "mission_loadouts"),

  /** Global Materialbörse room; the backend pokes {@code board} when a book-out changed offers. */
  MATERIALBOARD("materialboard", false, "materialboard"),

  /** Global refinery-order queue room; an exchange write pokes {@code queue} (REQ-XCH-030). */
  REFINERY("refinery", false, "refinery_queue"),

  /**
   * One refinery order's detail page, keyed by the order's id; an exchange write pokes {@code
   * order}, an exchange delete {@code deleted} (REQ-XCH-030, REQ-XCH-055).
   */
  REFINERY_ORDER("refinery-order", true, "refinery_order"),

  /**
   * Global bank-staff room; the backend pokes {@code requestQueue} when a booking request was
   * raised, corrected or cancelled through the exchange (REQ-XCH-030, REQ-BANK-068), and {@code
   * grid} and {@code requestQueue} after a currency wipe (REQ-PATCH-046).
   */
  BANK_STAFF("bank", false, "bank_staff"),

  /**
   * One bank account's detail room, keyed by the account's id; a currency wipe pokes {@code
   * account}, {@code bookings} and {@code chart} of every account it booked on (REQ-PATCH-046).
   */
  BANK_ACCOUNT("bank", true, "bank_account"),

  /**
   * Global org-unit bank room, which the request page joins too; the backend pokes {@code
   * orgUnitBank} for the same exchange writes.
   */
  ORGUNIT_BANK("orgunit-bank", false, "orgunit_bank"),

  /**
   * Global admin dashboard room: the backend pokes the section of the widget whose state changed;
   * only administrators may listen (REQ-UI-034).
   */
  ADMIN_DASHBOARD("admin-dashboard", false, "admin_dashboard"),

  /**
   * Global admin room of the patch-change page: the backend pokes {@code history} after a trigger
   * or a label correction; only administrators may listen (REQ-PATCH-008).
   */
  PATCH_CHANGE("patch-change", false, "patch_change"),

  /** A member's own state in the route tool, keyed by the member's id (REQ-TRADE-183). */
  TRADE_ROUTES_OWN("traderoutes", true, "traderoutes_own"),

  /** An org unit's route list, keyed by the unit's id (REQ-TRADE-184). */
  TRADE_ROUTES_UNIT("traderoutes-unit", true, "traderoutes_unit"),

  /**
   * Global room of all units' route lists for readers of every unit; the backend pokes {@code list}
   * and names no unit (REQ-TRADE-184).
   */
  TRADE_ROUTES_UNITS("traderoutes-units", false, "traderoutes_units"),

  /** Global route-data room; the backend pokes {@code data} for a new data version. */
  TRADE_ROUTES_DATA("traderoutes-data", false, "traderoutes_data"),

  /** Global admin room of the route tool; the backend pokes {@code switch} after a flip. */
  TRADE_ROUTES_ADMIN("traderoutes-admin", false, "traderoutes_admin");

  private static final Set<String> INVENTORY_ALL_SECTIONS = Set.of("stock", "stock-levels");
  private static final Set<String> SHIPS_SECTIONS = Set.of("ships");
  private static final Set<String> HANGAR_OWN_SECTIONS = Set.of("ships", "loadouts");
  private static final Set<String> BLUEPRINTS_OWN_SECTIONS = Set.of("list");
  private static final Set<String> LOADOUTS_SECTIONS = Set.of("loadouts");
  private static final Set<String> MATERIALBOARD_SECTIONS = Set.of("board");
  private static final Set<String> CATALOGUE_ADMIN_SECTIONS =
      Set.of(
          "starmap",
          "shops",
          "factions",
          "items",
          "runs",
          "review",
          "scmdb",
          "corrections",
          "blueprint-aliases",
          "loaner-revisions",
          "loaner-texts",
          "loaner-pairs");
  private static final Set<String> TRADE_ROUTES_OWN_SECTIONS =
      Set.of("jobs", "saved", "shares", "overheads", "reports", "flight", "flight-history");
  private static final Set<String> ADMIN_DASHBOARD_SECTIONS =
      Set.of(
          AdminDashboardLiveSync.DELETION_REQUESTS,
          AdminDashboardLiveSync.DISCORD_REGISTRATIONS,
          AdminDashboardLiveSync.TERMS,
          AdminDashboardLiveSync.SYNC_STATUS);

  private final @NotNull String prefix;
  private final boolean perResource;
  private final @NotNull String metricLabel;

  /**
   * Returns the wire prefix, the part of a topic string before the first colon.
   *
   * @return the prefix, e.g. {@code hangar-unit}
   */
  @NotNull
  public String prefix() {
    return prefix;
  }

  /**
   * Tells whether a topic of this class names one resource by id.
   *
   * @return {@code true} for a per-resource room such as {@code hangar:{id}}, {@code false} for a
   *     global one such as {@code materialboard}
   */
  public boolean perResource() {
    return perResource;
  }

  /**
   * Returns the section keys a frame on this class may carry.
   *
   * @return the immutable whitelist
   */
  @NotNull
  public Set<String> allowedSections() {
    return switch (this) {
      case INVENTORY_ALL -> INVENTORY_ALL_SECTIONS;
      case CATALOGUE -> Set.of("catalogue", "loaners", "starmap");
      case CATALOGUE_ADMIN -> CATALOGUE_ADMIN_SECTIONS;
      case ORDER ->
          Set.of(
              "header",
              "actions",
              "dialogs",
              "kpi",
              "materials",
              "aggregated",
              "items",
              "item-stock",
              "handovers",
              "item-handovers",
              "item-handover-lines",
              "blueprint-owners",
              "assignees",
              "participations",
              "money");
      case ORDERS_QUEUE -> Set.of("queue", "demand");
      case SUPPLY_NEEDS -> Set.of("needs", "mine", "stats");
      case SUPPLY_DONATIONS -> Set.of("donations");
      case PURCHASING_DEALS -> Set.of("deals");
      case HANGAR_OWN -> HANGAR_OWN_SECTIONS;
      case HANGAR_UNIT, HANGAR_UNITS -> SHIPS_SECTIONS;
      case BLUEPRINTS_OWN -> BLUEPRINTS_OWN_SECTIONS;
      case REPUTATION_OWN, REPUTATION_UNITS -> Set.of("standings");
      case LOADOUTS_OWN, MISSION_LOADOUTS -> LOADOUTS_SECTIONS;
      case LOADOUT_SHARE -> Set.of("share");
      case LOADOUT_ADMIN -> Set.of("bans", "reports");
      case MISSION_TEMPLATES -> Set.of("list");
      case MISSION -> Set.of("crew", "finance", "routes", "flight");
      case OPERATION -> Set.of("missions");
      case MATERIALBOARD -> MATERIALBOARD_SECTIONS;
      case REFINERY -> Set.of("queue");
      case REFINERY_ORDER -> Set.of("order", "store", "deleted");
      case BANK_STAFF -> Set.of("grid", "requestQueue");
      case BANK_ACCOUNT -> Set.of("account", "bookings", "chart");
      case ORGUNIT_BANK -> Set.of("orgUnitBank");
      case ADMIN_DASHBOARD -> ADMIN_DASHBOARD_SECTIONS;
      case PATCH_CHANGE -> Set.of("history");
      case TRADE_ROUTES_OWN -> TRADE_ROUTES_OWN_SECTIONS;
      case TRADE_ROUTES_UNIT, TRADE_ROUTES_UNITS -> Set.of("list");
      case TRADE_ROUTES_DATA -> Set.of("data");
      case TRADE_ROUTES_ADMIN -> Set.of("switch");
    };
  }

  /**
   * Reduces a frame's raw section list to the admitted keys, filtered and de-duplicated in order.
   * An unknown key is dropped, so a section renamed on one side cannot travel as a key the other
   * side ignores.
   *
   * @param raw the sections as the caller named them, possibly containing nulls
   * @return the admitted keys, possibly empty
   */
  @NotNull
  public List<String> clipSections(@Nullable List<String> raw) {
    if (raw == null || raw.isEmpty()) {
      return List.of();
    }
    LinkedHashSet<String> kept = new LinkedHashSet<>();
    for (String section : raw) {
      if (section != null && allowedSections().contains(section)) {
        kept.add(section);
      }
    }
    return List.copyOf(kept);
  }

  /**
   * Returns the bounded value used for the {@code topic_class} metric tag.
   *
   * <p>Distinct per class even where two classes share a wire prefix, so a dashboard never reads
   * two surfaces as the same series (REQ-OBS-011).
   *
   * @return the tag value, e.g. {@code hangar_unit}
   */
  @NotNull
  public String metricLabel() {
    return metricLabel;
  }
}
