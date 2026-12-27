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

package de.greluc.krt.profit.basetool.backend.db;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import de.greluc.krt.profit.basetool.backend.architecture.ModuleSubjects;
import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import javax.sql.DataSource;
import org.hibernate.annotations.Formula;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ResolvableType;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Holds the table-ownership map of REQ-DATA-020 against the migrated schema: every table has
 * exactly one owning module, and triggers and native SQL reach another module's table only through
 * a listed crossing.
 *
 * <p>The map is {@code architecture/table-ownership.txt}; {@code docs/specs/data-persistence.md}
 * renders it for readers. Every rule is proven able to fail by a fixture planted inside a
 * rolled-back transaction or a test-only class.
 */
@SpringBootTest
class TableOwnershipTest {

  /** The machine-readable map, one {@code table module} pair per line. */
  static final String OWNERSHIP_RESOURCE = "/architecture/table-ownership.txt";

  /** The backend modules of the target architecture that may own a table (plan §5.1). */
  static final Set<String> MODULES =
      Set.of(
          "kernel",
          "platform",
          "audit",
          "notification",
          "livesync",
          "navigation",
          "catalogue",
          "identity",
          "orgunit",
          "scope",
          "sharing",
          "admin",
          "dashboard",
          "leadership",
          "personalinventory",
          "reputation",
          "hangar",
          "blueprint",
          "loadout",
          "inventory",
          "mission",
          "refinery",
          "joborder",
          "materialexchange",
          "operation",
          "bank",
          "supply",
          "traderoute",
          "purchasing",
          "exchange",
          "patchchange",
          "privacy",
          "app");

  /** Today's table count; the sweep must see at least this many. */
  private static final int TABLE_FLOOR = 126;

  /** Today's user-defined trigger count; the sweep must see at least this many. */
  private static final int TRIGGER_FLOOR = 23;

  /** Today's count of native statements in repositories and entity formulas. */
  private static final int NATIVE_STATEMENT_FLOOR = 30;

  /**
   * A reviewed reach of a trigger or native statement into another module's tables.
   *
   * @param tables the foreign tables it names
   * @param reason why the crossing is accepted
   */
  record Crossing(@NotNull Set<String> tables, @NotNull String reason) {}

  /** The triggers that reach another module's tables, keyed by trigger name. */
  static final Map<String, Crossing> CROSS_MODULE_TRIGGERS =
      Map.ofEntries(
          Map.entry(
              "trg_mission_operation_payout",
              new Crossing(
                  Set.of("operation_payout_status"),
                  "Mission links and actual times share the operation's settlement guard"
                      + " (ADR-0375).")),
          Map.entry(
              "trg_mission_finance_operation_payout",
              new Crossing(
                  Set.of("operation_payout_status"),
                  "Finance entries share the linked operation's settlement guard (ADR-0375).")),
          Map.entry(
              "trg_participant_operation_payout",
              new Crossing(
                  Set.of("operation_payout_status"),
                  "Payout-relevant participant fields share the operation's settlement guard"
                      + " (ADR-0375).")),
          Map.entry(
              "trg_refinery_operation_payout",
              new Crossing(
                  Set.of("mission", "operation_payout_status"),
                  "A refinery input follows its mission link to the operation's settlement guard"
                      + " (ADR-0375).")),
          Map.entry(
              "trg_personal_blueprint_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "app_user"),
                  "V252 change feed: the exchange's key log is written with the blueprint row"
                      + " (ADR-0224); app_user is read to skip an account being deleted.")),
          Map.entry(
              "trg_default_blueprint_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "app_user"),
                  "V252 change feed for every owner of a default blueprint's product (ADR-0224).")),
          Map.entry(
              "trg_inventory_item_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "app_user", "org_unit"),
                  "V252/V260/V296 change feed: one entry per stock lot a row leaves or joins, and"
                      + " per org-stock lot of the unit whose pool it changes (ADR-0224,"
                      + " REQ-XCH-042).")),
          Map.entry(
              "trg_inventory_item_job_order_allocation_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "org_unit"),
                  "V296 org-stock feed: an earmark changes the lot of its shared row"
                      + " (REQ-XCH-042).")),
          Map.entry(
              "trg_inventory_item_mission_allocation_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "org_unit"),
                  "V296 org-stock feed: an earmark changes the lot of its shared row"
                      + " (REQ-XCH-042).")),
          Map.entry(
              "trg_org_unit_membership_exchange_change",
              new Crossing(
                  Set.of(
                      "exchange_change",
                      "inventory_item",
                      "app_user",
                      "job_order",
                      "job_order_participation",
                      "exchange_job_order_fingerprint"),
                  "V296 org-stock feed: a member joining a unit receives its pool, read from"
                      + " inventory_item (REQ-XCH-042); V447 job-order log: a membership that"
                      + " starts, ends or moves announces to the member the unit's job orders, read"
                      + " from job_order, job_order_participation and the fingerprints'"
                      + " announced units (REQ-OXCH-003).")),
          Map.entry(
              "trg_app_user_exchange_change",
              new Crossing(
                  Set.of(
                      "exchange_change",
                      "inventory_item",
                      "org_unit",
                      "job_order",
                      "job_order_assignees",
                      "exchange_job_order_fingerprint"),
                  "V297 org-stock feed: a renamed holder re-announces the lots they hold a shared"
                      + " row in, read from inventory_item (REQ-XCH-043); V447 job-order log: a"
                      + " renamed assignee announces the job orders of the client set they are on,"
                      + " read from job_order_assignees and job_order (REQ-OXCH-003).")),
          Map.entry(
              "trg_exchange_name_withholding_exchange_change",
              new Crossing(
                  Set.of(
                      "inventory_item", "org_unit", "app_user", "job_order", "job_order_assignees"),
                  "V297 org-stock feed: switching the name withholding re-announces the holder's"
                      + " lots, read from inventory_item (REQ-XCH-044); V447 job-order log: it"
                      + " announces the job orders of the client set the member is an assignee"
                      + " of, read from job_order_assignees and job_order (REQ-OXCH-003).")),
          Map.entry(
              "trg_mission_exchange_change",
              new Crossing(
                  Set.of(
                      "exchange_change",
                      "inventory_item",
                      "inventory_item_mission_allocation",
                      "org_unit"),
                  "V297 org-stock feed: a renamed mission re-announces the lots with an entry"
                      + " earmarked to it, read from the allocation table (REQ-XCH-043).")),
          Map.entry(
              "trg_ship_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "app_user"),
                  "V252 change feed: the ship id follows its owner (ADR-0224).")),
          Map.entry(
              "trg_refinery_order_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "app_user"),
                  "V367 change feed: the order id follows its owner (REQ-XCH-051).")),
          Map.entry(
              "trg_refinery_good_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "app_user"),
                  "V367 change feed: a good announces its order to the order's owner"
                      + " (REQ-XCH-051).")),
          Map.entry(
              "trg_org_unit_exchange_change",
              new Crossing(
                  Set.of(
                      "exchange_change",
                      "app_user",
                      "ship",
                      "inventory_item",
                      "bank_account",
                      "bank_booking_request",
                      "job_order",
                      "job_order_participation",
                      "exchange_job_order_fingerprint"),
                  "V293/V296/V365/V447 change feed: a renamed unit re-announces its ships, the"
                      + " lots of its pool, the booking requests on its bank accounts and its job"
                      + " orders of the client set, read from ship, inventory_item,"
                      + " bank_booking_request, job_order and job_order_participation, and its"
                      + " activation announces those job orders to its members (REQ-OXCH-003)."
                      + " A client never keeps a stale"
                      + " unit (REQ-XCH-017, REQ-XCH-042, REQ-BXCH-003).")),
          Map.entry(
              "trg_bank_booking_request_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "app_user"),
                  "V365 BANK_REQUEST feed: every write of a booking request is sequenced in its"
                      + " requester's feed (REQ-BXCH-003).")),
          Map.entry(
              "trg_bank_account_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "app_user"),
                  "V365 BANK_REQUEST feed: a renumbered, renamed or re-homed account re-announces"
                      + " the booking requests on and to it (REQ-BXCH-003).")),
          Map.entry(
              "trg_ship_type_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "app_user", "ship"),
                  "V462 change feed: a ship type gaining or losing its P4K GUID changes its"
                      + " typeStatus, so every ship of the type, read from ship, is re-announced"
                      + " to its owner (REQ-XCH-017).")),
          Map.entry(
              "trg_hangar_loaner_hidden_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "app_user"),
                  "V469 loaner feed: a hide mark that comes, goes or moves announces the member's"
                      + " loaner of its type, read from ship (REQ-XCH-058).")),
          Map.entry(
              "trg_ship_loadout_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "app_user", "ship"),
                  "V791 loadout feed: every write of a loadout is sequenced for its ship's owner,"
                      + " read from ship (REQ-LXCH-003).")),
          Map.entry(
              "trg_ship_loadouts_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "app_user", "ship_loadout"),
                  "V791 loadout feed: a ship that goes, changes its owner or changes its type"
                      + " announces its loadouts, read from ship_loadout before the cascade takes"
                      + " them (REQ-LXCH-003).")),
          Map.entry(
              "trg_ship_active_loadout_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "app_user", "ship"),
                  "V791 loadout feed: a changed active mark announces every loadout of the ship to"
                      + " its owner, read from ship (REQ-LXCH-003).")),
          Map.entry(
              "trg_ship_loadout_note_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "app_user", "ship"),
                  "V791 loadout feed: a note write is sequenced as LOADOUT_NOTE for the owner of"
                      + " the loadout's ship, read from ship (REQ-LXCH-003).")),
          Map.entry(
              "trg_share_code_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "app_user", "ship", "ship_loadout"),
                  "V791 loadout feed: a share that starts or ends announces its loadout to the"
                      + " owner of the ship, read from ship_loadout and ship (REQ-LXCH-003).")),
          Map.entry("trg_location_exchange_change", locationReannouncement("place")),
          Map.entry("trg_city_exchange_change", locationReannouncement("city")),
          Map.entry("trg_space_station_exchange_change", locationReannouncement("space station")),
          Map.entry("trg_starmap_object_exchange_change", locationReannouncement("starmap object")),
          Map.entry("trg_job_order_insert_exchange_dirty", orderMark("job order")),
          Map.entry("trg_job_order_update_exchange_dirty", orderMark("job order")),
          Map.entry("trg_job_order_material_exchange_dirty", orderMark("material line")),
          Map.entry("trg_job_order_item_exchange_dirty", orderMark("item line")),
          Map.entry("trg_job_order_assignees_exchange_dirty", orderMark("assignee entry")),
          Map.entry("trg_job_order_participation_exchange_dirty", orderMark("support row")),
          Map.entry("trg_material_claim_exchange_dirty", orderMark("claim")),
          Map.entry("trg_job_order_money_target_exchange_dirty", orderMark("target")),
          Map.entry("trg_job_order_money_operation_exchange_dirty", orderMark("money operation")),
          Map.entry(
              "trg_job_order_money_correction_entry_exchange_dirty", orderMark("money correction")),
          Map.entry("trg_job_order_money_holder_exchange_dirty", orderMark("money holder")),
          Map.entry(
              "trg_job_order_money_account_holding_exchange_dirty",
              orderMark("Bank account position")),
          Map.entry(
              "trg_inventory_item_job_order_allocation_exchange_dirty", earmarkMark("earmark")),
          Map.entry("trg_inventory_item_exchange_dirty", earmarkMark("earmarked stock row")),
          Map.entry("trg_org_unit_exchange_dirty", hierarchyMark("unit's place in the hierarchy")),
          Map.entry("trg_org_unit_insert_exchange_dirty", hierarchyMark("new active Profit area")),
          Map.entry("trg_org_unit_delete_exchange_dirty", hierarchyMark("deleted Profit area")),
          Map.entry(
              "trg_exchange_job_order_fingerprint_audience",
              new Crossing(
                  Set.of("job_order", "job_order_participation", "job_order_assignees"),
                  "V447 job-order log: a fingerprint stores the units and assignees it is"
                      + " announced to, read from the order, its active support and its assignees"
                      + " in the worker's snapshot (REQ-OXCH-003, ADR-0406).")),
          Map.entry(
              "trg_exchange_job_order_fingerprint_exchange_change",
              new Crossing(
                  Set.of("job_order", "org_unit", "app_user"),
                  "V447 job-order log: a changed fingerprint announces its order in the logs of"
                      + " its units and assignees, an existing unit or account only, and a first"
                      + " one only for an order of the client set, read from job_order"
                      + " (REQ-OXCH-003, ADR-0406).")),
          Map.entry(
              "trg_exchange_job_order_fingerprint_window",
              new Crossing(
                  Set.of("job_order"),
                  "V449 window run: a fingerprint records whether it was written outside the"
                      + " client set, judged from the order's status, closing instant and kind in"
                      + " the worker's snapshot (REQ-OXCH-003, ADR-0406).")),
          Map.entry(
              "trg_job_order_assignees_exchange_change",
              new Crossing(
                  Set.of("exchange_change", "exchange_job_order_fingerprint", "app_user"),
                  "V447 job-order log: an assignee's own note announces the order to that member"
                      + " alone, while the order is in the client set by its stored settlementOpen"
                      + " (REQ-OXCH-003).")));

  /**
   * The crossing of a V445 trigger on a job-order table that marks its order for the exchange
   * fingerprint worker.
   *
   * @param row what was written, as the reason names it
   * @return the crossing into the exchange's dirty marks
   */
  private static @NotNull Crossing orderMark(@NotNull String row) {
    return new Crossing(
        Set.of("exchange_job_order_dirty"),
        "V445 dirty mark: a written "
            + row
            + " marks its order for the exchange fingerprint worker (REQ-OXCH-003, ADR-0406).");
  }

  /**
   * The crossing of a V445 trigger on a Lager table that marks the job orders stock is earmarked
   * for.
   *
   * @param row what was written, as the reason names it
   * @return the crossing into the exchange's dirty marks and the job orders they reference
   */
  private static @NotNull Crossing earmarkMark(@NotNull String row) {
    return new Crossing(
        Set.of("exchange_job_order_dirty", "job_order"),
        "V445 dirty mark: a written "
            + row
            + " changes the open amount of the job order it is earmarked for, which the mark"
            + " names after reading it from job_order (REQ-OXCH-003, ADR-0406).");
  }

  /**
   * The crossing of a V445 trigger on {@code org_unit} that marks the job orders of the client set
   * when the Profit hierarchy changes.
   *
   * @param change what changed, as the reason names it
   * @return the crossing into the exchange's dirty marks, read from job orders and fingerprints
   */
  private static @NotNull Crossing hierarchyMark(@NotNull String change) {
    return new Crossing(
        Set.of("exchange_job_order_dirty", "exchange_job_order_fingerprint", "job_order"),
        "V445 dirty mark: a "
            + change
            + " can flip responsibilityInvalid, so every job order of the client set is marked,"
            + " selected from job_order and the stored settlementOpen of"
            + " exchange_job_order_fingerprint (REQ-OXCH-003, REQ-ORDERS-055, ADR-0406).");
  }

  /**
   * The crossing of a V359 trigger that re-announces the entries at the places a catalogue row
   * changes the location reference of.
   *
   * @param row what changed, as the reason names it
   * @return the crossing into the change feed and the tables holding the entries
   */
  private static @NotNull Crossing locationReannouncement(@NotNull String row) {
    return new Crossing(
        Set.of(
            "exchange_change", "app_user", "ship", "inventory_item", "org_unit", "refinery_order"),
        "V359/V367 change feed: a "
            + row
            + " whose change alters a place's location reference re-announces the ships, stock"
            + " lots, refinery orders and org-stock lots at that place, read from ship,"
            + " inventory_item and refinery_order (REQ-XCH-018, REQ-XCH-051).");
  }

  /**
   * The native statements that reach another module's tables, keyed {@code Owner#member}: a
   * repository method or an entity field carrying {@code @Formula}.
   */
  static final Map<String, Crossing> CROSS_MODULE_NATIVE_SQL =
      Map.of(
          "InventoryItemRepository#findExchangeLots",
          new Crossing(
              Set.of(
                  "city", "game_item", "location", "material", "space_station", "starmap_object"),
              "Read-only join of catalogue names into the exchange's stock lots; a downward read"
                  + " into catalogue."),
          "InventoryItemRepository#findExchangeLotsByKeys",
          new Crossing(
              Set.of(
                  "city", "game_item", "location", "material", "space_station", "starmap_object"),
              "The keyed variant of findExchangeLots; the same downward read into catalogue."),
          "InventoryItemRepository#findExchangeOrgLots",
          new Crossing(
              Set.of(
                  "city", "game_item", "location", "material", "space_station", "starmap_object"),
              "The org-stock variant of findExchangeLots; the same downward read into catalogue."),
          "InventoryItemRepository#findExchangeOrgLotsByKeys",
          new Crossing(
              Set.of(
                  "city", "game_item", "location", "material", "space_station", "starmap_object"),
              "The keyed variant of findExchangeOrgLots; the same downward read into catalogue."),
          "MaterialExchangeOfferRepository#findActiveStockByInventoryItemIdArray",
          new Crossing(
              Set.of("inventory_item", "material"),
              "Reads the active offers on the Lager rows a delete holds, with their material names,"
                  + " binding the row ids as one array however many a wipe locks; a downward read"
                  + " into inventory and catalogue (ADR-0362)."),
          "PersonalBlueprintRepository#grantDefaultBlueprintsToAllUsers",
          new Crossing(
              Set.of("app_user"),
              "Reads the active accounts to grant the default set in one statement; a downward"
                  + " read into identity."),
          "OperationPayoutStatusRepository#rekeyDeletedMember",
          new Crossing(
              Set.of("mission", "mission_participant"),
              "Reads the deleted member's participation in the operation's missions to re-key the"
                  + " payout mark for the account deletion; a downward read into mission"
                  + " (REQ-DATA-008)."));

  /** The only classes allowed to run SQL that no repository declares, each with its reason. */
  static final Map<String, String> DYNAMIC_NATIVE_SQL_CLASSES =
      Map.of(
          "de.greluc.krt.profit.basetool.backend.platform.internal.DatabaseLoginSuperuserMetric",
          "Reads the login's superuser attribute from pg_roles at startup; names no table"
              + " (REQ-DATA-050).",
          "de.greluc.krt.profit.basetool.backend.platform.internal.DatabaseLoginOwnershipMetric",
          "Reads from the catalog at startup whether the login may act as an owner; names no table"
              + " (REQ-DATA-051).",
          "de.greluc.krt.profit.basetool.backend.privacy.api.DataExportService",
          "Runs the Art. 15 export sections that every module declares.",
          "de.greluc.krt.profit.basetool.backend.privacy.api.PersonSearchService",
          "Runs the person search over the columns every module declares.",
          "de.greluc.krt.profit.basetool.backend.platform.api.LockWaitBound",
          "Reads and sets the transaction's lock_timeout; names no table (ADR-0421).",
          "de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsMover",
          "Re-points the member-referencing columns the modules declare during an account merge.",
          "de.greluc.krt.profit.basetool.backend.exchange.internal.ChangeSourceTransactionManager",
          "Binds the change-source setting the V252 triggers read; names no table.",
          "de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapPlaceRows",
          "Reads and writes the starmap link of the nine UEX location tables, all of catalogue.",
          "de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapObjectMover",
          "Moves a GUID between two starmap objects and re-points the fixed list of columns that"
              + " name one, all of catalogue (REQ-P4K-116).");

  private static final String BASE_PACKAGE = "de.greluc.krt.profit.basetool.backend";

  @MockitoBean private RoleRepository roleRepository;

  @MockitoBean private SquadronRepository squadronRepository;

  @Autowired private DataSource dataSource;

  @Autowired private EntityManagerFactory entityManagerFactory;

  @Test
  @DisplayName("every table of the schema has exactly one owning module, and no owner is stale")
  void everyTableHasExactlyOneOwner() {
    SchemaCatalog schema = SchemaCatalog.read(new JdbcTemplate(dataSource));
    assertThat(schema.tables())
        .as("tables in the schema (a sweep matching none would pass vacuously)")
        .hasSizeGreaterThanOrEqualTo(TABLE_FLOOR);

    assertThat(duplicateOwners(readOwnershipLines()))
        .as("tables listed more than once in %s; a table has exactly one owner", OWNERSHIP_RESOURCE)
        .isEmpty();
    Map<String, String> owners = ownership();
    assertThat(new TreeSet<>(owners.values()))
        .as("owners that are not a module of the target architecture (plan §5.1)")
        .isSubsetOf(MODULES);
    assertThat(unownedTables(schema, owners))
        .as(
            """
            Tables without an owner. Add each to %s and to the ownership table of \
            docs/specs/data-persistence.md, naming the module whose aggregate it stores.\
            """,
            OWNERSHIP_RESOURCE)
        .isEmpty();
    Set<String> stale = new TreeSet<>(owners.keySet());
    stale.removeAll(schema.tables());
    assertThat(stale).as("owned tables that no longer exist in the schema").isEmpty();
  }

  @Test
  @DisplayName("triggers reach another module's tables only through a listed crossing")
  void triggersCrossModulesOnlyThroughListedCrossings() {
    SchemaCatalog schema = SchemaCatalog.read(new JdbcTemplate(dataSource));
    assertThat(schema.triggers())
        .as("user-defined triggers (an emptied selection would pass vacuously)")
        .hasSizeGreaterThanOrEqualTo(TRIGGER_FLOOR);

    Map<String, Set<String>> crossings = triggerCrossings(schema, ownership());
    assertThat(crossings)
        .as(
            """
            Triggers that reach another module's tables, against CROSS_MODULE_TRIGGERS. A trigger \
            is a write path the owning module cannot see: move the reaction into the owner's \
            module API, or list the crossing with its reason.\
            """)
        .isEqualTo(expectedTables(CROSS_MODULE_TRIGGERS));
  }

  @Test
  @DisplayName("native statements reach another module's tables only through a listed crossing")
  void nativeStatementsCrossModulesOnlyThroughListedCrossings() {
    Map<String, String> owners = ownership();
    Set<String> tables = SchemaCatalog.read(new JdbcTemplate(dataSource)).tables();
    Map<String, NativeStatement> statements = new TreeMap<>();
    for (Class<?> repository : repositoryInterfaces()) {
      statements.putAll(nativeStatementsOf(repository));
    }
    statements.putAll(formulaStatements());
    assertThat(statements)
        .as("native statements found (an emptied selection would pass vacuously)")
        .hasSizeGreaterThanOrEqualTo(NATIVE_STATEMENT_FLOOR);

    Map<String, Set<String>> crossings = nativeCrossings(statements, tables, owners);
    assertThat(crossings)
        .as(
            """
            Native statements that reach another module's tables, against \
            CROSS_MODULE_NATIVE_SQL. JPQL and the module API keep a dependency visible; a native \
            string does not. Use the owner's API, or list the crossing with its reason.\
            """)
        .isEqualTo(expectedTables(CROSS_MODULE_NATIVE_SQL));
  }

  @Test
  @DisplayName("SQL outside repositories runs only in the listed registry classes")
  void dynamicNativeSqlRunsOnlyInListedClasses() {
    JavaClasses production = ModuleSubjects.importBackendMainClasses();
    Set<String> callers = dynamicSqlCallers(production);
    assertThat(callers)
        .as(
            """
            Classes that run SQL no repository declares, against DYNAMIC_NATIVE_SQL_CLASSES. Such \
            a string can name any module's table unseen; declare the statement on the owning \
            module's repository instead.\
            """)
        .isEqualTo(new TreeSet<>(DYNAMIC_NATIVE_SQL_CLASSES.keySet()));
  }

  @Test
  @DisplayName("proof: a planted table without an owner is reported")
  void aPlantedTableWithoutAnOwnerIsReported() throws SQLException {
    Set<String> unowned =
        RolledBackTransaction.run(
            dataSource,
            jdbc -> {
              jdbc.execute("CREATE TABLE g10_planted_unowned (id UUID PRIMARY KEY)");
              return unownedTables(SchemaCatalog.read(jdbc), ownership());
            });
    assertThat(unowned).containsExactly("g10_planted_unowned");
  }

  @Test
  @DisplayName("proof: a duplicate owner line is reported")
  void aDuplicateOwnerLineIsReported() {
    assertThat(duplicateOwners(List.of("city catalogue", "city hangar", "ship hangar")))
        .containsExactly("city");
  }

  @Test
  @DisplayName("proof: a planted trigger writing another module's table is reported")
  void aPlantedCrossModuleTriggerIsReported() throws SQLException {
    Map<String, Set<String>> crossings =
        RolledBackTransaction.run(
            dataSource,
            jdbc -> {
              jdbc.execute(
                  """
                  CREATE FUNCTION g10_planted_city_changed() RETURNS TRIGGER AS $$
                  BEGIN
                      INSERT INTO system_setting (key, value) VALUES ('g10', NEW.name);
                      RETURN NULL;
                  END;
                  $$ LANGUAGE plpgsql
                  """);
              jdbc.execute(
                  """
                  CREATE TRIGGER g10_planted_city_trigger AFTER INSERT ON city
                  FOR EACH ROW EXECUTE FUNCTION g10_planted_city_changed()
                  """);
              return triggerCrossings(SchemaCatalog.read(jdbc), ownership());
            });
    assertThat(crossings).containsEntry("g10_planted_city_trigger", Set.of("system_setting"));
  }

  @Test
  @DisplayName("proof: a planted native query reaching another module's table is reported")
  void aPlantedCrossModuleNativeQueryIsReported() {
    Set<String> tables = SchemaCatalog.read(new JdbcTemplate(dataSource)).tables();
    Map<String, Set<String>> crossings =
        nativeCrossings(nativeStatementsOf(PlantedCityRepository.class), tables, ownership());
    assertThat(crossings)
        .containsEntry(
            PlantedCityRepository.class.getSimpleName() + "#countAuditRows", Set.of("audit_event"))
        .doesNotContainKey(PlantedCityRepository.class.getSimpleName() + "#countCities");
  }

  @Test
  @DisplayName("proof: a planted class running SQL outside a repository is reported")
  void aPlantedDynamicSqlCallerIsReported() {
    JavaClasses planted = new ClassFileImporter().importClasses(PlantedNativeSqlCaller.class);
    assertThat(dynamicSqlCallers(planted)).containsExactly(PlantedNativeSqlCaller.class.getName());
  }

  /**
   * Reads the ownership map.
   *
   * @return table mapped to its owning module
   */
  static @NotNull Map<String, String> ownership() {
    Map<String, String> owners = new TreeMap<>();
    for (String line : readOwnershipLines()) {
      String[] parts = line.split("\\s+");
      owners.put(parts[0], parts[1]);
    }
    return owners;
  }

  private static List<String> readOwnershipLines() {
    InputStream in = TableOwnershipTest.class.getResourceAsStream(OWNERSHIP_RESOURCE);
    Objects.requireNonNull(in, OWNERSHIP_RESOURCE);
    List<String> lines = new ArrayList<>();
    try (BufferedReader reader =
        new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
      String line;
      while ((line = reader.readLine()) != null) {
        if (!line.isBlank()) {
          lines.add(line.strip());
        }
      }
    } catch (IOException e) {
      throw new IllegalStateException(OWNERSHIP_RESOURCE, e);
    }
    return lines;
  }

  private static Set<String> duplicateOwners(List<String> lines) {
    Set<String> seen = new TreeSet<>();
    Set<String> duplicates = new TreeSet<>();
    for (String line : lines) {
      String table = line.split("\\s+")[0];
      if (!seen.add(table)) {
        duplicates.add(table);
      }
    }
    return duplicates;
  }

  private static Set<String> unownedTables(SchemaCatalog schema, Map<String, String> owners) {
    Set<String> unowned = new TreeSet<>(schema.tables());
    unowned.removeAll(owners.keySet());
    return unowned;
  }

  private static Map<String, Set<String>> triggerCrossings(
      SchemaCatalog schema, Map<String, String> owners) {
    Map<String, Set<String>> crossings = new TreeMap<>();
    for (SchemaCatalog.Trigger trigger : schema.triggers()) {
      String owner = owners.get(trigger.table());
      Set<String> foreign = new TreeSet<>();
      for (String source : schema.reachableFunctions(trigger.function()).values()) {
        for (String table : SqlReferences.tables(source, schema.tables())) {
          if (!Objects.equals(owners.get(table), owner)) {
            foreign.add(table);
          }
        }
      }
      if (!foreign.isEmpty()) {
        crossings.put(trigger.name(), foreign);
      }
    }
    return crossings;
  }

  /**
   * One native statement and the table whose module owns it.
   *
   * @param ownerTable the table of the repository's entity or of the entity carrying the formula
   * @param sql the statement
   */
  private record NativeStatement(String ownerTable, String sql) {}

  private Map<String, NativeStatement> nativeStatementsOf(Class<?> repository) {
    Class<?> entity =
        ResolvableType.forClass(repository).as(Repository.class).getGeneric(0).resolve();
    if (entity == null) {
      return Map.of();
    }
    String ownerTable = tableOf(entity);
    Map<String, NativeStatement> statements = new LinkedHashMap<>();
    for (Method method : repository.getDeclaredMethods()) {
      Query query = method.getAnnotation(Query.class);
      NativeQuery nativeQuery = method.getAnnotation(NativeQuery.class);
      String sql = null;
      if (query != null && query.nativeQuery()) {
        sql = query.value();
      } else if (nativeQuery != null) {
        sql = nativeQuery.value();
      }
      if (sql != null) {
        statements.put(
            repository.getSimpleName() + "#" + method.getName(),
            new NativeStatement(ownerTable, sql));
      }
    }
    return statements;
  }

  private Map<String, NativeStatement> formulaStatements() {
    Map<String, NativeStatement> statements = new LinkedHashMap<>();
    for (var entity : entityManagerFactory.getMetamodel().getEntities()) {
      Class<?> type = entity.getJavaType();
      for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
        for (Field field : c.getDeclaredFields()) {
          Formula formula = field.getAnnotation(Formula.class);
          if (formula != null) {
            statements.put(
                c.getSimpleName() + "#" + field.getName(),
                new NativeStatement(tableOf(type), formula.value()));
          }
        }
      }
    }
    return statements;
  }

  private String tableOf(Class<?> entity) {
    return entityManagerFactory
        .unwrap(SessionFactoryImplementor.class)
        .getMappingMetamodel()
        .getEntityDescriptor(entity)
        .getMappedTableDetails()
        .getTableName()
        .toLowerCase(Locale.ROOT);
  }

  private static Map<String, Set<String>> nativeCrossings(
      Map<String, NativeStatement> statements, Set<String> tables, Map<String, String> owners) {
    Map<String, Set<String>> crossings = new TreeMap<>();
    statements.forEach((key, statement) -> {
      String owner = owners.get(statement.ownerTable());
      Set<String> foreign = new TreeSet<>();
      for (String table : SqlReferences.tables(statement.sql(), tables)) {
        if (!Objects.equals(owners.get(table), owner)) {
          foreign.add(table);
        }
      }
      if (!foreign.isEmpty()) {
        crossings.put(key, foreign);
      }
    });
    return crossings;
  }

  private static Collection<Class<?>> repositoryInterfaces() {
    JavaClasses production = ModuleSubjects.importBackendMainClasses();
    List<Class<?>> repositories = new ArrayList<>();
    for (JavaClass c : production) {
      if (c.isInterface() && c.isAssignableTo(Repository.class)) {
        repositories.add(c.reflect());
      }
    }
    return repositories;
  }

  private static Set<String> dynamicSqlCallers(JavaClasses classes) {
    Set<String> callers = new TreeSet<>();
    for (JavaClass c : classes) {
      for (JavaMethodCall call : c.getMethodCallsFromSelf()) {
        if (isDynamicSql(call)) {
          callers.add(c.getName());
        }
      }
    }
    return callers;
  }

  private static boolean isDynamicSql(JavaMethodCall call) {
    String owner = call.getTargetOwner().getName();
    return call.getName().startsWith("createNative")
        || owner.equals("org.springframework.jdbc.core.JdbcTemplate")
        || owner.equals("org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate")
        || owner.equals("org.springframework.jdbc.core.simple.JdbcClient")
        || owner.equals("java.sql.Statement")
        || owner.equals("java.sql.Connection");
  }

  private static Map<String, Set<String>> expectedTables(Map<String, Crossing> crossings) {
    Map<String, Set<String>> expected = new TreeMap<>();
    crossings.forEach((key, crossing) -> expected.put(key, new TreeSet<>(crossing.tables())));
    return expected;
  }

  /** A planted repository with one native query inside its module and one reaching audit. */
  interface PlantedCityRepository extends Repository<City, UUID> {

    /**
     * Counts cities.
     *
     * @return the count
     */
    @Query(value = "SELECT count(*) FROM city", nativeQuery = true)
    long countCities();

    /**
     * Counts audit rows from the catalogue module.
     *
     * @return the count
     */
    @Query(value = "SELECT count(*) FROM audit_event", nativeQuery = true)
    long countAuditRows();
  }

  /** A planted class that runs SQL outside any repository. */
  static final class PlantedNativeSqlCaller {

    private PlantedNativeSqlCaller() {}

    /**
     * Runs a native statement through the entity manager.
     *
     * @param entityManager the entity manager
     * @return the result
     */
    static Object run(EntityManager entityManager) {
      return entityManager.createNativeQuery("SELECT 1").getSingleResult();
    }
  }
}
