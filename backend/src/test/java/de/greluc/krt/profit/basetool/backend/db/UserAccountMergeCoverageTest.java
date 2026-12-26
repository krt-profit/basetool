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
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRows;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verifies that every column referencing {@code app_user} appears in exactly one of the two
 * classifications the {@code UserReassignmentParticipant}s declare, and that no classification
 * names a missing column.
 */
@SpringBootTest
@Transactional
class UserAccountMergeCoverageTest {

  @MockitoBean private RoleRepository roleRepository;

  @MockitoBean private SquadronRepository squadronRepository;

  @Autowired private DataSource dataSource;

  @Autowired private UserAccountMergeService mergeService;

  /** Member references stored without a foreign key. */
  private static final List<String> FK_LESS_BY_DESIGN =
      List.of(
          "audit_event.target_user_id",
          "bank_audit_event.target_user_id",
          "blueprint_external_alias.created_by",
          "operation_payout_status.participant_key");

  private static final String HOLDER_STAYS =
      "The holder is never dropped, it becomes an alias of the survivor's.";

  /**
   * The tables whose rows hang on a row the merge can drop as a duplicate, as {@code child ->
   * parent}, each with the reason nothing is lost.
   */
  private static final Map<String, String> CHILDREN_OF_DROPPED_ROWS =
      Map.of(
          "mission_finance_entry -> mission_participant",
          "Moves to the surviving participation before the drop.",
          "mission_crew -> mission_participant",
          "Moves, or gives way to the survivor's own crew place, before the drop.",
          "mission_participant_org_unit -> mission_participant",
          "The survivor's participation keeps its own org units.",
          "exchange_bulk_undo_run -> exchange_installation",
          "The run keeps the installation key it works by.",
          "job_order_linked_money_attempt -> job_order_money_holder",
          HOLDER_STAYS,
          "job_order_money_holder -> job_order_money_holder",
          HOLDER_STAYS,
          "job_order_money_holder_change -> job_order_money_holder",
          HOLDER_STAYS,
          "job_order_money_operation -> job_order_money_holder",
          HOLDER_STAYS,
          "job_order_money_recipient -> job_order_money_holder",
          HOLDER_STAYS);

  /**
   * Columns the sweep finds that do not reference a member, each excluded with a reason; currently
   * empty.
   */
  private static final Set<String> NOT_A_MEMBER_REFERENCE = Set.of();

  @Test
  @DisplayName("every column referencing a member is classified as following or staying")
  void everyUserReferencingColumnIsClassified() {
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);

    Set<String> inSchema =
        new LinkedHashSet<>(
            jdbc.queryForList(
                """
                SELECT src.relname || '.' || att.attname
                FROM pg_constraint con
                JOIN pg_class src ON src.oid = con.conrelid
                JOIN pg_class tgt ON tgt.oid = con.confrelid
                JOIN unnest(con.conkey) AS k(attnum) ON TRUE
                JOIN pg_attribute att ON att.attrelid = src.oid AND att.attnum = k.attnum
                WHERE con.contype = 'f' AND tgt.relname = 'app_user'
                ORDER BY 1
                """,
                String.class));
    inSchema.addAll(FK_LESS_BY_DESIGN);
    inSchema.removeAll(NOT_A_MEMBER_REFERENCE);

    assertThat(inSchema)
        .as("columns referencing app_user (a sweep matching none would pass vacuously)")
        .hasSizeGreaterThanOrEqualTo(40);

    Set<String> follows = new LinkedHashSet<>(mergeService.followedColumns());
    Set<String> stays = new LinkedHashSet<>(mergeService.staysWithTheAct());

    Set<String> classified = new LinkedHashSet<>(follows);
    classified.addAll(stays);

    Set<String> unclassified = new LinkedHashSet<>(inSchema);
    unclassified.removeAll(classified);
    assertThat(unclassified)
        .as(
            """
            These columns reference a member and the account merge has no opinion about them, so \
            the merge would silently leave their rows on the emptied account. Decide which side \
            each belongs on and declare it in the owning module's UserReassignmentParticipant as \
            followed (it says "this belongs to X") or as staying (it says "X did this, then"). Do \
            not pick whichever list is shorter.\
            """)
        .isEmpty();

    Set<String> stale = new LinkedHashSet<>(classified);
    stale.removeAll(inSchema);
    assertThat(stale)
        .as(
            "classified columns that no longer exist in the schema — a stale decision reads as a"
                + " considered one")
        .isEmpty();

    Set<String> both = new LinkedHashSet<>(follows);
    both.retainAll(stays);
    assertThat(both).as("a column classified as both following and staying").isEmpty();
  }

  @Test
  @DisplayName("every table hanging on a row the merge can drop has a decision")
  void everyChildOfADroppedRowHasADecision() {
    List<String> deduped =
        mergeService.inRunOrder().stream()
            .flatMap(participant -> participant.followsTheMember().stream())
            .filter(rows -> !rows.conflictKeys().isEmpty())
            .map(OwnedRows::table)
            .toList();

    List<String> children =
        new JdbcTemplate(dataSource)
            .queryForList(
                """
                SELECT DISTINCT child.relname || ' -> ' || parent.relname
                FROM pg_constraint con
                JOIN pg_class child ON child.oid = con.conrelid
                JOIN pg_class parent ON parent.oid = con.confrelid
                WHERE con.contype = 'f' AND parent.relname = ANY (?)
                """,
                String.class,
                (Object) deduped.toArray(String[]::new));

    assertThat(children)
        .as(
            """
            Rows of these tables hang on a row the account merge deletes when both accounts hold \
            it. Without a step of its own they vanish with it or block the merge. Move them to \
            the surviving row first, or record here why nothing is lost.\
            """)
        .containsExactlyInAnyOrderElementsOf(CHILDREN_OF_DROPPED_ROWS.keySet());
  }
}
