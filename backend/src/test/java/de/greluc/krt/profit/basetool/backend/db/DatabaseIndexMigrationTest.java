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

import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import java.util.List;
import java.util.Locale;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Verifies the indexes the Flyway migrations leave in the test database: the ones they create are
 * present and the ones they drop are gone.
 */
@SpringBootTest
class DatabaseIndexMigrationTest {

  @MockitoBean private RoleRepository roleRepository;

  @MockitoBean private SquadronRepository squadronRepository;

  @Autowired private DataSource dataSource;

  /**
   * Spot-checks one representative index per migration with a non-trivial indexing strategy (V34,
   * V35, V48, V65, V92, V122) in the live test schema.
   */
  @Test
  void flywayMigrationAddsExpectedIndexes() {
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);

    assertIndexExists(jdbc, "ship", "idx_ship_owner_id");
    assertIndexDefContains(
        jdbc,
        "trade_market_observation",
        "pk_trade_market_observation",
        "(material_price_id, observation_id)");
    assertIndexDefContains(
        jdbc,
        "trade_market_observation",
        "ix_trade_market_observation_received",
        "(first_seen_at)");
    assertIndexExists(jdbc, "inventory_item", "idx_inventory_item_location_id");
    assertIndexExists(jdbc, "mission", "idx_mission_name_trgm");
    assertIndexExists(jdbc, "mission", "idx_mission_owner");
    assertIndexExists(jdbc, "personal_inventory_item", "idx_personal_inventory_item_owner_name");
    assertIndexExists(jdbc, "mission", "idx_mission_operation_id");
    assertIndexExists(jdbc, "mission_participant", "uq_mission_participant_user");
    assertIndexExists(jdbc, "job_order_handover", "idx_job_order_handover_job_order_id");
    assertIndexExists(jdbc, "job_order_handover_item", "idx_job_order_handover_item_handover_id");
    assertIndexExists(jdbc, "refinery_yield", "idx_refinery_yield_terminal_material");
    assertIndexExists(jdbc, "inventory_item", "idx_inventory_item_stack_key");
    assertIndexExists(jdbc, "inventory_item", "idx_inventory_item_item_stack_key");
    assertIndexDefContains(
        jdbc,
        "inventory_item",
        "idx_inventory_item_item_stack_key",
        "game_item_id",
        "user_id",
        "location_id",
        "personal",
        "owning_org_unit_id",
        "where (game_item_id is not null)");
    assertIndexExists(
        jdbc, "material_external_alias", "uq_material_external_alias_source_lower_name");
    assertIndexExists(jdbc, "bank_account", "uq_bank_account_org_unit");
    assertIndexExists(jdbc, "bank_account", "uq_bank_account_singleton_cartel");
    assertIndexExists(jdbc, "bank_account", "uq_bank_account_singleton_cartel_bank");
    assertIndexExists(jdbc, "bank_account_grant", "idx_bank_account_grant_account");
    assertIndexExists(jdbc, "bank_posting", "idx_bank_posting_account_created");
    assertIndexExists(jdbc, "bank_posting", "idx_bank_posting_transaction");
    assertIndexExists(jdbc, "bank_holder_posting", "idx_bank_holder_posting_holder_created");
    assertIndexExists(jdbc, "bank_holder_posting", "idx_bank_holder_posting_transaction");
    assertIndexExists(jdbc, "bank_audit_event", "idx_bank_audit_event_occurred");
    assertIndexExists(jdbc, "bank_audit_event", "idx_bank_audit_event_account");
    assertIndexExists(
        jdbc, "manufacturer_uex_company", "idx_manufacturer_uex_company_manufacturer");
    assertIndexExists(jdbc, "job_order_assignees", "idx_job_order_assignees_user_id");
    assertIndexExists(jdbc, "bank_transaction", "idx_bank_transaction_initiated_by");
    assertIndexExists(jdbc, "app_user", "idx_app_user_approved_by_id");
    assertIndexExists(jdbc, "app_user", "idx_app_user_pending_approval");
    assertIndexExists(jdbc, "job_order", "idx_job_order_active_priority");
    assertIndexDefContains(
        jdbc,
        "app_user",
        "idx_app_user_pending_approval",
        "created_at",
        "approval_status",
        "'PENDING'");
    assertIndexDefContains(
        jdbc,
        "job_order",
        "idx_job_order_active_priority",
        "priority",
        "display_id DESC",
        "status",
        "'OPEN'",
        "'IN_PROGRESS'");
    assertIndexExists(jdbc, "material_exchange_request", "idx_material_exchange_request_status");
    assertIndexExists(jdbc, "material_exchange_request", "idx_material_exchange_request_owner");
    assertIndexExists(jdbc, "audit_event", "idx_audit_event_target");
    assertIndexExists(jdbc, "bank_audit_event", "idx_bank_audit_event_actor");
    assertIndexExists(jdbc, "bank_audit_event", "idx_bank_audit_event_target");
    assertIndexDefContains(
        jdbc,
        "notification",
        "idx_notification_created_unread",
        "created_at",
        "where (is_read = false)");
    assertIndexExists(
        jdbc, "material_exchange_request_interest", "uq_material_exchange_request_interest");
    assertIndexExists(jdbc, "material_claim", "idx_material_claim_claimed_by_user_id");
    assertIndexExists(jdbc, "mission_unit", "idx_mission_unit_responsible_user_id");
    assertIndexExists(jdbc, "org_unit", "idx_org_unit_grand_admiral_user_id");
    assertIndexExists(
        jdbc, "material_exchange_offer", "idx_material_exchange_offer_owning_org_unit_id");
    assertIndexExists(
        jdbc, "material_exchange_request", "idx_material_exchange_request_owning_org_unit_id");
    assertIndexExists(jdbc, "job_order_handover", "idx_job_order_handover_executing_user_id");
    assertIndexExists(jdbc, "bank_account_grant", "idx_bank_account_grant_granted_by");
    assertIndexExists(jdbc, "bank_booking_request", "idx_bank_booking_request_decided_by");
    assertIndexExists(
        jdbc, "bank_booking_request", "idx_bank_booking_request_resulting_transaction_id");
    assertIndexDefContains(
        jdbc, "mission_crew_job_types", "idx_mission_crew_job_types_job_type_id", "job_type_id");
    assertIndexDefContains(
        jdbc,
        "bank_transaction",
        "idx_bank_transaction_counterparty_user_id",
        "counterparty_user_id",
        "where (counterparty_user_id is not null)");
    assertIndexExists(jdbc, "personal_blueprint", "idx_personal_blueprint_product_key");
    assertIndexDefContains(
        jdbc, "exchange_change", "idx_exchange_change_resource_key", "resource", "entity_key");
    assertIndexDefContains(
        jdbc, "exchange_journal", "idx_exchange_journal_resource_key", "resource", "entity_key");
    assertIndexDefContains(
        jdbc,
        "job_order_money_holder_change",
        "idx_job_order_money_holder_change_target",
        "(order_id, target_holder_id)");
    assertIndexDefContains(
        jdbc,
        "job_order_money_recipient",
        "idx_job_order_money_recipient_corrected_into",
        "(order_id, corrected_into_id)");
    assertIndexDefContains(
        jdbc,
        "job_order_money_recipient",
        "idx_job_order_money_recipient_corrects",
        "create unique index",
        "(order_id, corrects_id)");
    assertIndexDefContains(
        jdbc,
        "job_order_linked_money_attempt",
        "idx_order_linked_money_active",
        "create unique index",
        "(order_id, operation_id)",
        "where active");
    assertIndexDefContains(
        jdbc,
        "job_order_linked_money_attempt",
        "idx_order_attempt_account_holding",
        "(order_id, account_holding_id, holding_bank_account_id)");
    assertIndexDefContains(
        jdbc,
        "job_order_linked_money_attempt",
        "idx_order_attempt_destination_account_holding",
        "(order_id, destination_account_holding_id, destination_bank_account_id)");
    assertIndexDefContains(
        jdbc,
        "job_order_money_operation",
        "idx_order_operation_account_holding",
        "(order_id, account_holding_id)");
    assertLoanerIndexes(jdbc);
    assertCatalogueLookupIndexes(jdbc);
  }

  /**
   * The indexes {@code V486} drops are gone, and the key of each redundant one still leads an index
   * without a predicate on its table, so no lookup or foreign-key check loses its access path.
   */
  @Test
  void redundantAndUnusableIndexesAreDropped() {
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    List<CoveredKey> redundant =
        List.of(
            new CoveredKey("idx_user_roles_user_id", "user_roles", "user_id"),
            new CoveredKey("idx_mission_owning_org_unit_id", "mission", "owning_org_unit_id"),
            new CoveredKey("idx_mission_managers_mission", "mission_managers", "mission_id"),
            new CoveredKey(
                "idx_mission_crew_participant_id", "mission_crew", "mission_participant_id"),
            new CoveredKey(
                "idx_mission_crew_job_types_crew_id", "mission_crew_job_types", "mission_crew_id"),
            new CoveredKey("idx_inventory_item_material_id", "inventory_item", "material_id"),
            new CoveredKey(
                "idx_inv_job_order_alloc_item",
                "inventory_item_job_order_allocation",
                "inventory_item_id"),
            new CoveredKey(
                "idx_inv_mission_alloc_item",
                "inventory_item_mission_allocation",
                "inventory_item_id"),
            new CoveredKey(
                "idx_inv_donation_alloc_item",
                "inventory_item_donation_allocation",
                "inventory_item_id"),
            new CoveredKey(
                "idx_personal_inventory_item_owner", "personal_inventory_item", "owner_user_id"),
            new CoveredKey("idx_personal_blueprint_owner", "personal_blueprint", "owner_user_id"),
            new CoveredKey(
                "idx_operation_payout_status_operation", "operation_payout_status", "operation_id"),
            new CoveredKey(
                "idx_job_order_money_commitment_order", "job_order_money_commitment", "order_id"),
            new CoveredKey(
                "idx_job_order_money_commitment_change_commitment",
                "job_order_money_commitment_change",
                "order_id, commitment_id"));
    List<String> unusable =
        List.of(
            "idx_game_item_classification",
            "idx_material_name_trgm",
            "idx_blueprint_produced_item_guid",
            "idx_material_exchange_offer_item_name",
            "idx_material_exchange_request_item_name",
            "idx_org_unit_kind");

    for (CoveredKey covered : redundant) {
      assertIndexAbsent(jdbc, covered.index());
      assertKeyLeadsAnIndex(jdbc, covered.table(), covered.key());
    }
    for (String index : unusable) {
      assertIndexAbsent(jdbc, index);
    }
  }

  /**
   * Pins the indexes of the catalogue's hot reads: the UEX game-version gauge, the stat-coverage
   * gauge per source and the exchange's item lookup by display name.
   *
   * @param jdbc the template bound to the live Postgres test schema
   */
  private static void assertCatalogueLookupIndexes(JdbcTemplate jdbc) {
    assertIndexDefContains(
        jdbc,
        "game_item",
        "idx_game_item_uex_game_version_seen",
        "(uex_game_version_seen)",
        "where (uex_game_version_seen is not null)");
    assertIndexDefContains(
        jdbc, "game_item_stat", "idx_game_item_stat_source_item", "(source, game_item_id)");
    assertIndexDefContains(jdbc, "game_item", "idx_game_item_name_lower", "(lower((name)::text))");
    assertIndexDefContains(
        jdbc, "game_item", "idx_game_item_class_name_upper", "(upper((class_name)::text))");
  }

  /**
   * Pins the indexes of the loaner matrix and the loaner rows (REQ-HANGAR-021…044): the reads of
   * the newest revision and application, the foreign-key indexes, and the partial unique index the
   * reconciler's {@code ON CONFLICT} insert relies on.
   *
   * @param jdbc the template bound to the live Postgres test schema
   */
  private static void assertLoanerIndexes(JdbcTemplate jdbc) {
    assertIndexDefContains(
        jdbc,
        "loaner_matrix_revision",
        "idx_loaner_matrix_revision_first_read",
        "(first_read_at desc)");
    assertIndexDefContains(
        jdbc,
        "loaner_matrix_text_ship_type",
        "idx_loaner_matrix_text_ship_type_ship_type",
        "(ship_type_id)");
    assertIndexDefContains(
        jdbc,
        "loaner_matrix_application",
        "idx_loaner_matrix_application_applied",
        "(applied_at desc)");
    assertIndexDefContains(
        jdbc,
        "loaner_matrix_application",
        "idx_loaner_matrix_application_revision",
        "(revision_id)");
    assertIndexDefContains(
        jdbc,
        "ship",
        "uq_ship_loaner_per_owner_and_type",
        "create unique index",
        "(owner_id, ship_type_id)",
        "where ((origin)::text = 'loaner'::text)");
    assertIndexDefContains(
        jdbc, "loaner_pair_override", "idx_loaner_pair_override_loaner_type", "(loaner_type_id)");
    assertIndexDefContains(
        jdbc, "hangar_loaner_hidden", "idx_hangar_loaner_hidden_ship_type", "(ship_type_id)");
  }

  private static void assertIndexExists(JdbcTemplate jdbc, String table, String indexName) {
    List<String> rows =
        jdbc.queryForList(
            "SELECT indexname FROM pg_indexes WHERE tablename = ? AND indexname = ?",
            String.class,
            table,
            indexName);
    assertThat(rows)
        .as("Expected Flyway-managed index %s on table %s to be present", indexName, table)
        .isNotEmpty();
  }

  /**
   * Asserts that the {@code pg_get_indexdef} text of {@code indexName} on {@code table} contains
   * every fragment, case-insensitively, pinning the index shape rather than only its name.
   *
   * @param jdbc the template bound to the live Postgres test schema
   * @param table the table owning the index
   * @param indexName the index whose {@code pg_indexes.indexdef} text is inspected
   * @param fragments substrings that must all appear in the definition
   */
  private static void assertIndexDefContains(
      JdbcTemplate jdbc, String table, String indexName, String... fragments) {
    List<String> defs =
        jdbc.queryForList(
            "SELECT indexdef FROM pg_indexes WHERE tablename = ? AND indexname = ?",
            String.class,
            table,
            indexName);
    assertThat(defs).as("Expected index %s on table %s to be present", indexName, table).hasSize(1);
    String indexDef = defs.get(0).toLowerCase(Locale.ROOT);
    for (String fragment : fragments) {
      assertThat(indexDef)
          .as("Index %s definition should pin fragment '%s'", indexName, fragment)
          .contains(fragment.toLowerCase(Locale.ROOT));
    }
  }

  /**
   * Asserts that no table of the test schema holds an index named {@code indexName}.
   *
   * @param jdbc the template bound to the live Postgres test schema
   * @param indexName the dropped index
   */
  private static void assertIndexAbsent(JdbcTemplate jdbc, String indexName) {
    assertThat(
            jdbc.queryForList(
                "SELECT tablename FROM pg_indexes WHERE indexname = ?", String.class, indexName))
        .as("Expected index %s to be dropped", indexName)
        .isEmpty();
  }

  /**
   * Asserts that a B-tree index without a predicate on {@code table} starts with exactly the
   * columns of {@code key}, so an equality lookup on that key still reads through an index.
   *
   * @param jdbc the template bound to the live Postgres test schema
   * @param table the table owning the key
   * @param key the leading columns, comma-separated as {@code pg_get_indexdef} prints them
   */
  private static void assertKeyLeadsAnIndex(JdbcTemplate jdbc, String table, String key) {
    List<String> defs =
        jdbc.queryForList(
            "SELECT indexdef FROM pg_indexes WHERE tablename = ?", String.class, table);
    assertThat(defs)
        .as("Expected an index on %s led by (%s)", table, key)
        .anyMatch(def -> {
          String indexDef = def.toLowerCase(Locale.ROOT);
          return !indexDef.contains(" where ")
              && (indexDef.contains("using btree (" + key + ")")
                  || indexDef.contains("using btree (" + key + ", "));
        });
  }

  /**
   * An index {@code V486} drops because another index of its table leads with the same key.
   *
   * @param index the dropped index
   * @param table the table it was on
   * @param key its columns, comma-separated as {@code pg_get_indexdef} prints them
   */
  private record CoveredKey(String index, String table, String key) {}
}
