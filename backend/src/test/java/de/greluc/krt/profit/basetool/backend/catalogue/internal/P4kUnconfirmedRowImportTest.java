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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * A row an import keeps although it does not confirm it holds no origin any more, neither for its
 * columns nor for the entries of its lists, until an import confirms it again (REQ-P4K-085).
 */
@SpringBootTest
@Transactional
class P4kUnconfirmedRowImportTest {

  private static final String GUID = "guid";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  /** A fixture record whose row owns a list. */
  private enum Owner {
    CONTRACT(
        "projections.contracts",
        "b74ed677-1f03-4e8e-abed-8896d3bc0e2d",
        "debugName",
        "game_contract",
        "game_contract_pickup_place",
        "contract_id"),
    BLUEPRINT_POOL(
        "definitions.blueprintPools",
        "6876ee7a-114b-4414-9af1-bfdcdd303204",
        "className",
        "blueprint_pool",
        "blueprint_pool_slot",
        "pool_id"),
    CONTRACT_SCENARIO(
        "contractScenarios",
        "197edd18-dfd6-4ad4-b061-88cf56632e3c",
        "className",
        "game_contract_scenario",
        "game_contract_scenario_tier",
        "scenario_id"),
    GAME_FACTION(
        "definitions.factions",
        "01bcfe41-40d7-48a6-bab2-eac7d902e9b2",
        "className",
        "game_faction",
        "game_faction_friendly_fire",
        "game_faction_id"),
    PERK_LIST(
        "definitions.reputationPerks",
        "3d1543be-bfb7-471e-b985-ef34a7a711b0",
        "className",
        "reputation_perk_list",
        "reputation_perk",
        "reputation_perk_list_id"),
    RESOURCE_TYPE(
        P4kReducedRecords.RESOURCE_TYPES,
        "addc9aa4-5d2d-4c0d-b01b-ad2b2e50a5d6",
        "className",
        "resource_type",
        "resource_type_cargo_container",
        "resource_type_id");

    private final String dataset;
    private final UUID guid;
    private final String nameCell;
    private final String table;
    private final String entryTable;
    private final String ownerColumn;

    Owner(
        @NotNull String dataset,
        @NotNull String guid,
        @NotNull String nameCell,
        @NotNull String table,
        @NotNull String entryTable,
        @NotNull String ownerColumn) {
      this.dataset = dataset;
      this.guid = UUID.fromString(guid);
      this.nameCell = nameCell;
      this.table = table;
      this.entryTable = entryTable;
      this.ownerColumn = ownerColumn;
    }

    @NotNull
    private ObjectNode tree() {
      return this == RESOURCE_TYPE ? P4kTestCatalogues.reducedTree() : P4kTestCatalogues.tree();
    }
  }

  @ParameterizedTest
  @EnumSource(Owner.class)
  void aRowAPartialCatalogueLeavesOut_keepsItsEntriesWithoutOrigins(@NotNull Owner owner) {
    ObjectNode root = owner.tree();
    P4kReducedRecords.remove(root, owner.dataset, GUID, owner.guid.toString());
    P4kReducedRecords.partial(root, owner.dataset);

    assertWithdrawnUntilConfirmed(owner, root);
  }

  @ParameterizedTest
  @EnumSource(Owner.class)
  void aListedRowWhoseClassNameCannotBeRead_keepsItsEntriesWithoutOrigins(@NotNull Owner owner) {
    ObjectNode root = owner.tree();
    P4kReducedRecords.row(root, owner.dataset, GUID, owner.guid.toString())
        .set(owner.nameCell, P4kCells.withState("unreadable"));

    assertWithdrawnUntilConfirmed(owner, root);
  }

  @ParameterizedTest
  @EnumSource(Owner.class)
  void aStampedRowListedWithoutAClassName_keepsItsOrigins(@NotNull Owner owner) {
    runs.apply(P4kTestCatalogues.bytes(owner.tree()), false);
    final long attested = entries(owner, "e.p4k_value_origin");
    assertThat(attested).isPositive();
    jdbc.update(
        "UPDATE %s SET p4k_deleted_at = now() WHERE p4k_uuid = ?".formatted(owner.table),
        owner.guid);
    entityManager.clear();
    ObjectNode root = owner.tree();
    P4kReducedRecords.row(root, owner.dataset, GUID, owner.guid.toString())
        .set(owner.nameCell, P4kCells.withState("unreadable"));

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(entries(owner, "e.p4k_value_origin")).isEqualTo(attested);
    assertThat(attestsAColumn(owner)).isTrue();
  }

  @Test
  void theLocationQueriesOfAContractAPartialCatalogueLeavesOut_holdNoOrigin() {
    runs.apply(P4kTestCatalogues.bytes(Owner.CONTRACT.tree()), false);
    assertThat(attestedQueries()).isPositive();
    ObjectNode root = Owner.CONTRACT.tree();
    P4kReducedRecords.remove(root, Owner.CONTRACT.dataset, GUID, Owner.CONTRACT.guid.toString());
    P4kReducedRecords.partial(root, Owner.CONTRACT.dataset);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(attestedQueries()).isZero();
  }

  private void assertWithdrawnUntilConfirmed(
      @NotNull Owner owner, @NotNull ObjectNode unconfirmed) {
    byte[] confirming = P4kTestCatalogues.bytes(owner.tree());
    runs.apply(confirming, false);
    final long entries = entries(owner, "*");
    final long attested = entries(owner, "e.p4k_value_origin");
    assertThat(attested).isPositive();
    assertThat(attestsAColumn(owner)).isTrue();

    runs.apply(P4kTestCatalogues.bytes(unconfirmed), false);

    assertThat(entries(owner, "*")).isEqualTo(entries);
    assertThat(entries(owner, "e.p4k_value_origin")).isZero();
    assertThat(attestsAColumn(owner)).isFalse();
    final long version = version(owner);

    UUID repeated = runs.apply(P4kTestCatalogues.bytes(unconfirmed), false).runId();

    assertThat(version(owner)).isEqualTo(version);
    assertThat(P4kImportRuns.report(changeRepository, repeated))
        .filteredOn(change -> owner.guid.equals(change.getGuid()))
        .extracting(P4kImportChange::getChangeType)
        .doesNotContain(P4kChangeType.CHANGED);

    runs.apply(confirming, false);

    assertThat(entries(owner, "e.p4k_value_origin")).isEqualTo(attested);
    assertThat(attestsAColumn(owner)).isTrue();
  }

  private long entries(@NotNull Owner owner, @NotNull String counted) {
    entityManager.flush();
    return jdbc.queryForObject(
        "SELECT count(%s) FROM %s e JOIN %s r ON r.id = e.%s WHERE r.p4k_uuid = ?"
            .formatted(counted, owner.entryTable, owner.table, owner.ownerColumn),
        Long.class,
        owner.guid);
  }

  private long version(@NotNull Owner owner) {
    entityManager.flush();
    return jdbc.queryForObject(
        "SELECT version FROM %s WHERE p4k_uuid = ?".formatted(owner.table), Long.class, owner.guid);
  }

  private boolean attestsAColumn(@NotNull Owner owner) {
    entityManager.flush();
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT p4k_value_origins <> '{}'::jsonb FROM %s WHERE p4k_uuid = ?"
                .formatted(owner.table),
            Boolean.class,
            owner.guid));
  }

  private long attestedQueries() {
    entityManager.flush();
    return jdbc.queryForObject(
        "SELECT count(q ->> 'origin') FROM game_contract c"
            + " CROSS JOIN LATERAL jsonb_array_elements(c.location_queries) q WHERE c.p4k_uuid = ?",
        Long.class,
        Owner.CONTRACT.guid);
  }
}
