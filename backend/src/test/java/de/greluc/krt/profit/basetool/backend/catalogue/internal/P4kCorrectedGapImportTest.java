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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A correction wins over an entry of a list, or a field of one, the export cannot read: the list is
 * judged as a whole only with its corrections (REQ-P4K-003, REQ-P4K-092).
 */
@SpringBootTest
@Transactional
class P4kCorrectedGapImportTest {

  private static final String CONTRACTS = "projections.contracts";
  private static final UUID BATTAGLIA = UUID.fromString("b74ed677-1f03-4e8e-abed-8896d3bc0e2d");
  private static final String GAINS = "game_contract_reputation_gain";
  private static final String AMOUNTS =
      "SELECT e.amount::text FROM game_contract_reputation_gain e JOIN game_contract r"
          + " ON r.id = e.contract_id WHERE r.p4k_uuid = ? ORDER BY e.position";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '`',
      value = {
        "projections.contracts | b74ed677-1f03-4e8e-abed-8896d3bc0e2d | reputationGains/0/amount"
            + " | CONTRACT | reputationGains[0].amount | | 321"
            + " | game_contract | game_contract_reputation_gain | contract_id | amount | 321",
        "projections.contracts | b74ed677-1f03-4e8e-abed-8896d3bc0e2d | pickupPlaces/1/objectType"
            + " | CONTRACT | pickupPlaces[1].objectType | | \"Moon\""
            + " | game_contract | game_contract_pickup_place | contract_id | object_type | Moon",
        "definitions.factions | 01bcfe41-40d7-48a6-bab2-eac7d902e9b2 | enemyFactions/0"
            + " | GAME_FACTION | enemyGuids | 0 | \"29e65591-d776-49a4-9a98-eb1fd7c51fcc\""
            + " | game_faction | game_faction_enemy | game_faction_id"
            + " | (SELECT p4k_uuid FROM game_faction WHERE id = e.enemy_id)"
            + " | 29e65591-d776-49a4-9a98-eb1fd7c51fcc",
        "definitions.factions | 01bcfe41-40d7-48a6-bab2-eac7d902e9b2"
            + " | friendlyFireBehaviorOverrides/0/reactionType"
            + " | GAME_FACTION | friendlyFire[0].reaction | | \"Hostile\""
            + " | game_faction | game_faction_friendly_fire | game_faction_id | reaction | Hostile",
        "definitions.factions | 01bcfe41-40d7-48a6-bab2-eac7d902e9b2"
            + " | friendlyFireBehaviorOverrides/0 | GAME_FACTION | friendlyFire | 0"
            + " | {\"reaction\":\"Hostile\",\"allowFriendlyFire\":true}"
            + " | game_faction | game_faction_friendly_fire | game_faction_id | reaction | Hostile",
        "definitions.reputationPerks | 3d1543be-bfb7-471e-b985-ef34a7a711b0 |"
            + " perks/0/perk/sourceType | REPUTATION_PERK_LIST | perks[0].perkType | | \"KrtPerk\""
            + " | reputation_perk_list | reputation_perk | reputation_perk_list_id | perk_type |"
            + " KrtPerk",
        "definitions.blueprintPools | 6876ee7a-114b-4414-9af1-bfdcdd303204"
            + " | blueprintRewards/0/weight | BLUEPRINT_POOL | slots[0].weight | | 2.5"
            + " | blueprint_pool | blueprint_pool_slot | pool_id | weight | 2.5",
        "contractScenarios | 197edd18-dfd6-4ad4-b061-88cf56632e3c"
            + " | factionRewardTiers/0/factionReputation | CONTRACT_SCENARIO"
            + " | factionTiers[0].factionReputationGuid | |"
            + " \"6fe6526a-4ae0-44ec-a5b7-4a1a7f8bdc97\""
            + " | game_contract_scenario | game_contract_scenario_tier | scenario_id"
            + " | faction_reputation_guid | 6fe6526a-4ae0-44ec-a5b7-4a1a7f8bdc97"
      })
  void anEntryNobodyCanRead_takesTheValueOfItsCorrection(
      @NotNull String dataset,
      @NotNull UUID guid,
      @NotNull String cell,
      @NotNull P4kKind kind,
      @NotNull String path,
      @Nullable Integer index,
      @NotNull String value,
      @NotNull String table,
      @NotNull String entryTable,
      @NotNull String owner,
      @NotNull String column,
      @NotNull String expected) {
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    String stored =
        "SELECT %s::text FROM %s e JOIN %s r ON r.id = e.%s WHERE r.p4k_uuid = ? ORDER BY 1"
            .formatted(column, entryTable, table, owner);
    final List<String> before = stored(stored, guid);
    makeUnreadable(P4kReducedRecords.row(root, dataset, "guid", guid.toString()), cell);
    correct(kind, guid, path, index, value);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();

    assertThat(before).isNotEmpty().doesNotContain(expected);
    assertThat(stored(stored, guid)).hasSameSizeAs(before).contains(expected);
    assertThat(unreadable(runId, guid)).isEmpty();
  }

  @Test
  void aStandingRuleNobodyCanRead_takesTheValueOfItsCorrection() {
    UUID faction = UUID.fromString("6fe6526a-4ae0-44ec-a5b7-4a1a7f8bdc97");
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    makeUnreadable(
        P4kReducedRecords.row(root, "definitions.factionReputations", "guid", faction.toString()),
        "hostilityParams/sourceType");
    correct(P4kKind.FACTION_REPUTATION, faction, "hostility.sourceType", null, "\"KrtRule\"");

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();

    assertThat(
            stored(
                "SELECT hostility_source_type FROM faction_reputation WHERE p4k_uuid = ?", faction))
        .containsExactly("KrtRule");
    assertThat(unreadable(runId, faction)).isEmpty();
  }

  @Test
  void aListStays_andTheCorrectionFindsNoTarget_whileAnotherEntryCannotBeRead() {
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    final List<String> before = stored(AMOUNTS, BATTAGLIA);
    ObjectNode row = P4kReducedRecords.row(root, CONTRACTS, "guid", BATTAGLIA.toString());
    makeUnreadable(row, "reputationGains/0/amount");
    makeUnreadable(row, "reputationGains/1/amount");
    P4kCorrection correction =
        correct(P4kKind.CONTRACT, BATTAGLIA, "reputationGains[0].amount", null, "321");

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();

    assertThat(before).hasSizeGreaterThan(1);
    assertThat(stored(AMOUNTS, BATTAGLIA)).as(GAINS).isEqualTo(before);
    assertThat(unreadable(runId, BATTAGLIA)).containsExactly("reputation_gains");
    entityManager.flush();
    assertThat(caseRepository.findAll())
        .filteredOn(open -> correction.getId().equals(open.getCorrectionId()))
        .extracting(P4kReviewCase::getReason)
        .containsExactly(P4kReviewReason.CORRECTION_TARGET_MISSING);
  }

  @NotNull
  private P4kCorrection correct(
      @NotNull P4kKind kind,
      @NotNull UUID guid,
      @NotNull String path,
      @Nullable Integer index,
      @NotNull String value) {
    return correctionRepository.saveAndFlush(
        P4kTestCorrections.curators(kind, guid, path, index, value));
  }

  /** Puts an unreadable cell at a path through objects, lists and their cells. */
  private static void makeUnreadable(@NotNull ObjectNode row, @NotNull String path) {
    String[] steps = path.split("/");
    JsonNode holder = row;
    for (int step = 0; step < steps.length - 1; step++) {
      holder = P4kReducedRecords.value(at(holder, steps[step]));
    }
    String last = steps[steps.length - 1];
    if (holder instanceof ArrayNode list) {
      list.set(Integer.parseInt(last), P4kCells.withState("unreadable"));
    } else {
      ((ObjectNode) holder).set(last, P4kCells.withState("unreadable"));
    }
  }

  @NotNull
  private static JsonNode at(@NotNull JsonNode holder, @NotNull String step) {
    return holder.isArray() ? holder.get(Integer.parseInt(step)) : holder.get(step);
  }

  @NotNull
  private List<String> stored(@NotNull String query, @NotNull UUID guid) {
    entityManager.flush();
    return jdbc.queryForList(query, String.class, guid);
  }

  @NotNull
  private List<String> unreadable(@NotNull UUID runId, @NotNull UUID guid) {
    return P4kImportRuns.report(changeRepository, runId).stream()
        .filter(change -> guid.equals(change.getGuid()))
        .filter(change -> "unreadable".equals(change.getNewValue()))
        .map(P4kImportChange::getFieldName)
        .toList();
  }
}
