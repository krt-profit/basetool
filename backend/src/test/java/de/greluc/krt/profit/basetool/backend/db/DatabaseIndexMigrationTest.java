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

/** Verifies that the indexes created by the Flyway migrations exist in the test database. */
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
    assertIndexExists(jdbc, "inventory_item", "idx_inventory_item_material_id");
    assertIndexExists(jdbc, "mission", "idx_mission_name_trgm");
    assertIndexExists(jdbc, "material", "idx_material_name_trgm");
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
}
