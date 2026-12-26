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
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.StreamSupport;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A cell the catalogue states but cannot read takes nothing away in any kind: the stored value
 * stays without its attestation, and a preview and an APPLY report the column. A cell the source
 * leaves out clears the stored value (REQ-P4K-003, REQ-P4K-085).
 */
@SpringBootTest
@Transactional
class P4kUnreadableValueImportTest {

  private static final String GUID = "guid";
  private static final String UNREADABLE = "unreadable";

  /** A kind of cost and of range no recipe of the Basetool knows. */
  private static final String UNKNOWN_KIND = "currency";

  private static final String CONTRACTS = "projections.contracts";
  private static final UUID BATTAGLIA = UUID.fromString("b74ed677-1f03-4e8e-abed-8896d3bc0e2d");
  private static final UUID VAUGHN = UUID.fromString("6876ee7a-114b-4414-9af1-bfdcdd303204");

  /** The fixture's perk list whose perks name a text. */
  private static final UUID PERKS = UUID.fromString("3d1543be-bfb7-471e-b985-ef34a7a711b0");

  private static final String PERK_OWNER = "reputation_perk_list_id";

  /** The United Wayfarers Club, whose released contracts grant reputation. */
  private static final UUID WAYFARERS = UUID.fromString("f9a36b95-12b8-4fe3-a465-cec1d548c94b");

  /** The fixture's light-armour blueprint. */
  private static final UUID ARMS = UUID.fromString("0037f308-adfc-4c4e-994f-cd477e895aab");

  /** The light-armour blueprint's key, which a SC Wiki blueprint carries. */
  private static final String ARMS_KEY = "BP_CRAFT_vgl_armor_light_arms_01_01_20";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private BlueprintRepository blueprintRepository;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @ParameterizedTest
  @CsvSource({
    "projections.contracts, b74ed677-1f03-4e8e-abed-8896d3bc0e2d, canBeShared/value,"
        + " game_contract, can_be_shared",
    "projections.contracts, b74ed677-1f03-4e8e-abed-8896d3bc0e2d, canBeShared/layer,"
        + " game_contract, can_be_shared_layer",
    "projections.contracts, b74ed677-1f03-4e8e-abed-8896d3bc0e2d, illegal/value,"
        + " game_contract, illegal",
    "projections.contracts, b74ed677-1f03-4e8e-abed-8896d3bc0e2d, title, game_contract, title",
    "projections.contracts, b74ed677-1f03-4e8e-abed-8896d3bc0e2d, timeToComplete,"
        + " game_contract, time_to_complete",
    "definitions.factions, 01bcfe41-40d7-48a6-bab2-eac7d902e9b2, factionType,"
        + " game_faction, faction_type",
    "definitions.factions, 01bcfe41-40d7-48a6-bab2-eac7d902e9b2, noLegalRights,"
        + " game_faction, no_legal_rights",
    "definitions.factions, 29e65591-d776-49a4-9a98-eb1fd7c51fcc, factionReputationRef,"
        + " game_faction, faction_reputation_id",
    "definitions.factionReputations, 6fe6526a-4ae0-44ec-a5b7-4a1a7f8bdc97, lawful,"
        + " faction_reputation, lawful",
    "definitions.factionReputations, 6fe6526a-4ae0-44ec-a5b7-4a1a7f8bdc97,"
        + " reputationContextPropertiesUi, faction_reputation, context_id",
    "definitions.reputationScopes, d1eb915e-95c8-43a7-b5c7-a612bb7a16c9, scopeName,"
        + " reputation_scope, scope_name",
    "definitions.reputationStandings, 177eb8d1-729a-4867-a164-a083153b30af, minReputation,"
        + " reputation_standing, min_reputation"
  })
  void aStoredValueStaysUnattested_andIsReported_whenItsCellCannotBeRead(
      @NotNull String dataset,
      @NotNull UUID guid,
      @NotNull String cell,
      @NotNull String table,
      @NotNull String column) {
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    Column stored = new Column(table, column, guid);
    final String before = stored.value();
    assertThat(stored.isAttested()).isTrue();
    setState(P4kReducedRecords.row(root, dataset, GUID, guid.toString()), cell, UNREADABLE);

    assertReported(root, guid, column);

    assertThat(stored.value()).isNotNull().isEqualTo(before);
    assertThat(stored.isAttested()).isFalse();
  }

  @Test
  void aContextsPrimaryScopeStaysUnattested_andIsReported_whenItsCellCannotBeRead() {
    UUID bountyHunters = UUID.fromString("72566f62-dff6-41d7-9267-974c0498abe8");
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode row =
        P4kReducedRecords.row(
            root, "definitions.reputationContexts", GUID, bountyHunters.toString());
    row.set("primaryScopeContext", row.at("/scopeContextList/value/0").deepCopy());
    runs.apply(P4kTestCatalogues.bytes(root), false);
    Column stored = new Column("reputation_context", "primary_scope_id", bountyHunters);
    final String before = stored.value();
    assertThat(stored.isAttested()).isTrue();
    setState(row, "primaryScopeContext", UNREADABLE);

    assertReported(root, bountyHunters, "primary_scope_id");

    assertThat(stored.value()).isNotNull().isEqualTo(before);
    assertThat(stored.isAttested()).isFalse();
  }

  @ParameterizedTest
  @CsvSource({
    "definitions.factions, 01bcfe41-40d7-48a6-bab2-eac7d902e9b2, enemyFactions,"
        + " game_faction, enemy_ids, game_faction_enemy, game_faction_id",
    "definitions.reputationScopes, d1eb915e-95c8-43a7-b5c7-a612bb7a16c9, standingMap/standings,"
        + " reputation_scope, standing_ids, reputation_scope_standing, scope_id",
    "definitions.reputationContexts, 72566f62-dff6-41d7-9267-974c0498abe8, scopeContextList,"
        + " reputation_context, scope_ids, reputation_context_scope, context_id"
  })
  void aStoredLinkListStaysUnattested_andIsReported_whenItsCellCannotBeRead(
      @NotNull String dataset,
      @NotNull UUID guid,
      @NotNull String cell,
      @NotNull String table,
      @NotNull String column,
      @NotNull String linkTable,
      @NotNull String owner) {
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    Column stored = new Column(table, column, guid);
    final List<String> before = entries(table, guid, linkTable, owner);
    assertThat(stored.isAttested()).isTrue();
    setState(P4kReducedRecords.row(root, dataset, GUID, guid.toString()), cell, UNREADABLE);

    assertReported(root, guid, column);

    assertThat(entries(table, guid, linkTable, owner)).isNotEmpty().isEqualTo(before);
    assertThat(stored.isAttested()).isFalse();
  }

  @ParameterizedTest
  @CsvSource({
    "projections.contracts, b74ed677-1f03-4e8e-abed-8896d3bc0e2d, pickupPlaces,"
        + " game_contract, pickup_places, game_contract_pickup_place, contract_id",
    "projections.contracts, b74ed677-1f03-4e8e-abed-8896d3bc0e2d, reputationGains,"
        + " game_contract, reputation_gains, game_contract_reputation_gain, contract_id",
    "projections.contracts, b74ed677-1f03-4e8e-abed-8896d3bc0e2d, standingRequirements,"
        + " game_contract, standing_requirements, game_contract_standing_requirement,"
        + " contract_id",
    "contractScenarios, 197edd18-dfd6-4ad4-b061-88cf56632e3c, factionRewardTiers,"
        + " game_contract_scenario, tiers, game_contract_scenario_tier, scenario_id",
    "definitions.factions, 01bcfe41-40d7-48a6-bab2-eac7d902e9b2, friendlyFireBehaviorOverrides,"
        + " game_faction, friendly_fire, game_faction_friendly_fire, game_faction_id",
    "definitions.reputationPerks, 3d1543be-bfb7-471e-b985-ef34a7a711b0, perks,"
        + " reputation_perk_list, perks, reputation_perk, reputation_perk_list_id",
    "definitions.blueprintPools, 6876ee7a-114b-4414-9af1-bfdcdd303204, blueprintRewards,"
        + " blueprint_pool, slots, blueprint_pool_slot, pool_id"
  })
  void theStoredEntriesStayUnattested_andAreReported_whenTheirListCannotBeRead(
      @NotNull String dataset,
      @NotNull UUID guid,
      @NotNull String cell,
      @NotNull String table,
      @NotNull String column,
      @NotNull String entryTable,
      @NotNull String owner) {
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    final List<String> before = entries(table, guid, entryTable, owner);
    assertThat(attestedEntries(table, guid, entryTable, owner)).isPositive();
    setState(P4kReducedRecords.row(root, dataset, GUID, guid.toString()), cell, UNREADABLE);

    assertReported(root, guid, column);

    assertThat(entries(table, guid, entryTable, owner)).isNotEmpty().isEqualTo(before);
    assertThat(attestedEntries(table, guid, entryTable, owner)).isZero();
  }

  @ParameterizedTest
  @CsvSource({
    "scopeGuid, unreadable, false",
    "scopeGuid, '\"Aurora\"', false",
    "factionReputationGuid, unreadable, true",
    "factionReputationGuid, 5, true",
    "factionReputationGuid, '\"Aurora\"', true"
  })
  void theEarnedScopesStay_whenAGainThatMayNameTheFactionCannotBeRead(
      @NotNull String cell, @NotNull String value, boolean everyFaction) {
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    Column scopes = new Column("faction_reputation", "earned_scope_ids", WAYFARERS);
    final List<String> before =
        entries(
            "faction_reputation",
            WAYFARERS,
            "faction_reputation_earned_scope",
            "faction_reputation_id");
    assertThat(scopes.isAttested()).isTrue();
    ((ObjectNode) wayfarersGain(root))
        .set(
            cell,
            UNREADABLE.equals(value)
                ? P4kCells.withState(UNREADABLE)
                : JsonMapper.shared().readTree(P4kCells.cell(value)));

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();

    assertThat(
            entries(
                "faction_reputation",
                WAYFARERS,
                "faction_reputation_earned_scope",
                "faction_reputation_id"))
        .isNotEmpty()
        .isEqualTo(before);
    assertThat(scopes.isAttested()).isFalse();
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> UNREADABLE.equals(change.getNewValue()))
        .filteredOn(change -> "earned_scope_ids".equals(change.getFieldName()))
        .extracting(P4kImportChange::getGuid)
        .containsExactlyInAnyOrderElementsOf(
            everyFaction
                ? P4kReducedRecords.keys(root, "definitions.factionReputations", GUID)
                : List.of(WAYFARERS));
  }

  @ParameterizedTest
  @ValueSource(strings = {"scopeGuid", "factionReputationGuid"})
  void theEarnedScopesStay_whenAGainDoesNotTellThem(@NotNull String cell) {
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    final List<String> before = earnedScopes();
    ((ObjectNode) wayfarersGain(root)).remove(cell);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(earnedScopes()).isNotEmpty().isEqualTo(before);
  }

  @Test
  void theEarnedScopesStay_whenItIsUnreadableWhetherTheirContractIsReleased() {
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    final List<String> before = earnedScopes();
    ObjectNode contract =
        P4kReducedRecords.rows(root, CONTRACTS)
            .valueStream()
            .filter(row -> row.toString().contains(WAYFARERS.toString()))
            .map(ObjectNode.class::cast)
            .findFirst()
            .orElseThrow();
    contract.put("notForRelease", 5);

    assertReported(root, WAYFARERS, "earned_scope_ids");

    assertThat(earnedScopes()).isNotEmpty().isEqualTo(before);
  }

  @NotNull
  private List<String> earnedScopes() {
    return entries(
        "faction_reputation",
        WAYFARERS,
        "faction_reputation_earned_scope",
        "faction_reputation_id");
  }

  @Test
  void aPoolsRewardSourcesStay_whenOneOfThemLacksAField() {
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    final List<String> before =
        entries("blueprint_pool", VAUGHN, "blueprint_pool_reward_source", "pool_id");
    P4kReducedRecords.rows(root, "declarations.blueprintRewardSources")
        .valueStream()
        .filter(P4kUnreadableValueImportTest::isVaughn)
        .map(ObjectNode.class::cast)
        .findFirst()
        .orElseThrow()
        .remove("contractId");

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(entries("blueprint_pool", VAUGHN, "blueprint_pool_reward_source", "pool_id"))
        .isNotEmpty()
        .isEqualTo(before);
  }

  @Test
  void aContractsValueAndList_areCleared_whenTheSourceLeavesThemOut() {
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    ObjectNode row = P4kReducedRecords.row(root, CONTRACTS, GUID, BATTAGLIA.toString());
    setState(row, "canBeShared/value", "absent");
    setState(row, "reputationGains", "null");

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();

    Column shared = new Column("game_contract", "can_be_shared", BATTAGLIA);
    assertThat(shared.value()).isNull();
    assertThat(shared.isAttested()).isFalse();
    assertThat(entries("game_contract", BATTAGLIA, "game_contract_reputation_gain", "contract_id"))
        .isEmpty();
    assertThat(unreadable(P4kImportRuns.report(changeRepository, runId), BATTAGLIA)).isEmpty();
  }

  @Test
  void aNewContract_reportsTheCellsItCannotRead() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode row = P4kReducedRecords.row(root, CONTRACTS, GUID, BATTAGLIA.toString());
    setState(row, "canBeShared/value", UNREADABLE);
    setState(row, "illegal/value", UNREADABLE);

    assertReported(root, BATTAGLIA, "can_be_shared", "illegal");

    assertThat(new Column("game_contract", "illegal", BATTAGLIA).value()).isNull();
  }

  @Test
  void aPoolsTotalWeightStays_whenItsCellCannotBeRead() {
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    Column weight = new Column("blueprint_pool", "total_weight", VAUGHN);
    final String before = weight.value();
    ObjectNode row =
        (ObjectNode)
            StreamSupport.stream(
                    P4kReducedRecords.rows(root, "projections.blueprintPoolWeights").spliterator(),
                    false)
                .filter(P4kUnreadableValueImportTest::isVaughn)
                .findFirst()
                .orElseThrow();
    setState(row, "totalWeight", UNREADABLE);

    assertReported(root, VAUGHN, "total_weight");

    assertThat(weight.value()).isNotNull().isEqualTo(before);
    assertThat(weight.isAttested()).isFalse();
  }

  @Test
  void aResourceTypesCargoBoxCheckAndContainersStay_whenTheirCellsCannotBeRead() {
    UUID ore = UUID.fromString("addc9aa4-5d2d-4c0d-b01b-ad2b2e50a5d6");
    ObjectNode root = P4kTestCatalogues.reducedTree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    Column check = new Column("resource_type", "validate_default_cargo_box", ore);
    final String before = check.value();
    String containerTable = "resource_type_cargo_container";
    final List<String> containers =
        entries("resource_type", ore, containerTable, "resource_type_id");
    ObjectNode row =
        P4kReducedRecords.row(root, P4kReducedRecords.RESOURCE_TYPES, GUID, ore.toString());
    setState(row, "validateDefaultCargoBox", UNREADABLE);
    setState(row, "defaultCargoContainers", UNREADABLE);

    assertReported(root, ore, "validate_default_cargo_box", "cargo_containers");

    assertThat(check.value()).isNotNull().isEqualTo(before);
    assertThat(check.isAttested()).isFalse();
    assertThat(entries("resource_type", ore, containerTable, "resource_type_id"))
        .isNotEmpty()
        .isEqualTo(containers);
    assertThat(attestedEntries("resource_type", ore, containerTable, "resource_type_id")).isZero();
  }

  @ParameterizedTest
  @ValueSource(strings = {"unreadable", "invalid"})
  void aShopKeepsItsValuesAndItsItems_whenTheirCellsCannotBeRead(@NotNull String state) {
    runs.apply(P4kTestCatalogues.fixtureBytes(), true);
    ObjectNode root = P4kTestCatalogues.tree();
    UUID guid = P4kShopFixtures.guid(root, P4kShopFixtures.CUBBY_BLAST);
    List<String> columns = List.of("brand", "kind", "inventory");
    final List<String> before =
        columns.stream().map(column -> new Column("shop", column, guid).value()).toList();
    final List<String> items = entries("shop", guid, "shop_item", "shop_id");
    ObjectNode shop = P4kShopFixtures.shop(root, P4kShopFixtures.CUBBY_BLAST);
    columns.forEach(column -> setState(shop, column, state));
    setState(shop, "itemGuids", state);

    assertReported(root, guid, "brand", "kind", "inventory", "itemGuids");

    assertThat(before).doesNotContainNull();
    assertThat(columns.stream().map(column -> new Column("shop", column, guid).value()))
        .containsExactlyElementsOf(before);
    assertThat(columns.stream().map(column -> new Column("shop", column, guid).isAttested()))
        .containsOnly(false);
    assertThat(entries("shop", guid, "shop_item", "shop_id")).isNotEmpty().isEqualTo(items);
    assertThat(attestedEntries("shop", guid, "shop_item", "shop_id")).isZero();
  }

  @Test
  void aShopKeepsItsBrand_whenTheColumnCannotHoldTheNewOne() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), true);
    ObjectNode root = P4kTestCatalogues.tree();
    UUID guid = P4kShopFixtures.guid(root, P4kShopFixtures.CUBBY_BLAST);
    Column brand = new Column("shop", "brand", guid);
    final String before = brand.value();
    P4kShopFixtures.shop(root, P4kShopFixtures.CUBBY_BLAST).put("brand", "x".repeat(65));

    assertReported(root, guid, "brand");

    assertThat(brand.value()).isNotNull().isEqualTo(before);
    assertThat(brand.isAttested()).isFalse();
  }

  @Test
  void aShipKeepsItsValues_whenTheirCellsCannotBeRead() {
    ShipType titan = new ShipType();
    titan.setName("Avenger Titan");
    titan.setClassName("AEGS_Avenger_Titan");
    shipTypeRepository.save(titan);
    UUID guid = P4kTestCatalogues.PLAYER_SHIP;
    ObjectNode readable = P4kTestCatalogues.tree();
    P4kReducedRecords.ship(readable, guid).putArray("itemPortTags").add("AEGS_Avenger");
    runs.apply(P4kTestCatalogues.bytes(readable), false);
    List<String> columns = List.of("mass", "health", "role", "item_port_tags", "installed_scu");
    final List<String> before =
        columns.stream().map(column -> new Column("ship_type", column, guid).value()).toList();

    assertReported(unreadableShip(), guid, columns.toArray(String[]::new));

    assertThat(before).doesNotContainNull();
    assertThat(columns.stream().map(column -> new Column("ship_type", column, guid).value()))
        .containsExactlyElementsOf(before);
    assertThat(columns.stream().map(column -> new Column("ship_type", column, guid).isAttested()))
        .containsOnly(false);
  }

  @Test
  void aShipKeepsItsCargo_whenTheColumnCannotHoldTheNewOne() {
    ShipType titan = new ShipType();
    titan.setName("Avenger Titan");
    titan.setClassName("AEGS_Avenger_Titan");
    shipTypeRepository.save(titan);
    UUID guid = P4kTestCatalogues.PLAYER_SHIP;
    ObjectNode storable = P4kTestCatalogues.tree();
    P4kReducedRecords.cargoByPurpose(storable, guid, 8.0, 0.0, 0.0, 8.0);
    runs.apply(P4kTestCatalogues.bytes(storable), false);
    Column scu = new Column("ship_type", "scu", guid);
    final String before = scu.value();
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.cargoByPurpose(root, guid, 1e9, 0.0, 0.0, 8.0);

    assertReported(root, guid, "scu", "freight_scu");

    assertThat(scu.value()).isNotNull().isEqualTo(before);
    assertThat(scu.isAttested()).isFalse();
  }

  @Test
  void aShipTheRunCreates_reportsTheCellsItCannotRead() {
    byte[] catalogue = P4kTestCatalogues.bytes(unreadableShip());

    UUID runId = runs.apply(catalogue, true).runId();

    assertThat(
            unreadable(
                P4kImportRuns.report(changeRepository, runId), P4kTestCatalogues.PLAYER_SHIP))
        .containsExactlyInAnyOrder("mass", "health", "role", "item_port_tags", "installed_scu");
  }

  @Test
  void aShipKeepsItsInsurance_andReportsIt_whenItCannotBeRead() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), true);
    List<String> columns = List.of("insurance_restore_on_claim", "insurance_expedite_fee");
    UUID guid = P4kTestCatalogues.PLAYER_SHIP;
    final List<String> before =
        columns.stream().map(column -> new Column("ship_type", column, guid).value()).toList();
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.ship(root, guid).put("insurance", 5);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();

    assertThat(before).doesNotContainNull();
    assertThat(columns.stream().map(column -> new Column("ship_type", column, guid).value()))
        .containsExactlyElementsOf(before);
    assertThat(unreadable(P4kImportRuns.report(changeRepository, runId), guid))
        .containsAll(columns);
  }

  @Test
  void aBlueprintKeepsItsValues_whenTheirCellsCannotBeRead() {
    Blueprint blueprint = new Blueprint();
    blueprint.setScwikiUuid(UUID.randomUUID());
    blueprint.setScwikiKey(ARMS_KEY);
    blueprintRepository.save(blueprint);
    runs.apply(P4kTestCatalogues.fixtureBytes(), true);
    List<String> columns =
        List.of(
            "produced_item_guid",
            "category_id",
            "craft_time_seconds",
            "p4k_craft_time_seconds",
            "is_available_by_default",
            "p4k_default_available",
            "dismantle_time_seconds",
            "p4k_dismantle_time_seconds",
            "dismantle_efficiency",
            "p4k_dismantle_efficiency");
    final List<String> before =
        columns.stream().map(column -> new Column("blueprint", column, ARMS).value()).toList();
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode presentation = P4kReducedRecords.blueprintPresentation(root, ARMS);
    for (String cell : List.of("producedItem", "category", "defaultAvailable", "dismantle")) {
      setState(presentation, cell, UNREADABLE);
    }
    setState(
        P4kReducedRecords.blueprintTiers(root, ARMS).getFirst(), "craftTimeSeconds", UNREADABLE);

    assertReported(
        root,
        ARMS,
        "produced_item_guid",
        "category_id",
        "craft_time_seconds",
        "is_available_by_default",
        "dismantle_time_seconds",
        "dismantle_efficiency",
        "dismantle_returns");

    assertThat(before).doesNotContainNull();
    assertThat(columns.stream().map(column -> new Column("blueprint", column, ARMS).value()))
        .containsExactlyElementsOf(before);
    assertThat(columns.stream().map(column -> new Column("blueprint", column, ARMS).isAttested()))
        .containsOnly(false);
  }

  @Test
  void theOfferingLocalitiesStay_whenOneOfThemIsNoGuid() {
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    Column localities = new Column("game_contract", "offer_locality_guids", BATTAGLIA);
    final String before = localities.value();
    ObjectNode row = P4kReducedRecords.row(root, CONTRACTS, GUID, BATTAGLIA.toString());
    JsonNode offer = P4kReducedRecords.value(row.get("offeredAt"));
    ((ArrayNode) P4kReducedRecords.value(offer.get("localityGuids"))).add("Aurora");

    assertReported(root, BATTAGLIA, "offer_locality_guids");

    assertThat(localities.value()).isNotEqualTo("{}").isEqualTo(before);
  }

  /** A list whose entries name a text, and the first of those texts. */
  private enum TextList {
    PLACES(
        BATTAGLIA, "pickup_places", "game_contract", "game_contract_pickup_place", "contract_id") {
      @Override
      ObjectNode textCell(@NotNull ObjectNode root) {
        ObjectNode row = P4kReducedRecords.row(root, CONTRACTS, GUID, BATTAGLIA.toString());
        return cell(first(row.get("pickupPlaces")).get("place"));
      }
    },
    PERK_NAMES(PERKS, "perks", "reputation_perk_list", "reputation_perk", PERK_OWNER) {
      @Override
      ObjectNode textCell(@NotNull ObjectNode root) {
        return cell(firstPerk(root).get("displayName"));
      }
    },
    PERK_DESCRIPTIONS(PERKS, "perks", "reputation_perk_list", "reputation_perk", PERK_OWNER) {
      @Override
      ObjectNode textCell(@NotNull ObjectNode root) {
        return cell(firstPerk(root).get("displayDescription"));
      }
    },
    REWARD_SOURCE_TITLES(
        VAUGHN, "reward_sources", "blueprint_pool", "blueprint_pool_reward_source", "pool_id") {
      @Override
      ObjectNode textCell(@NotNull ObjectNode root) {
        return StreamSupport.stream(
                P4kReducedRecords.rows(root, "declarations.blueprintRewardSources").spliterator(),
                false)
            .filter(P4kUnreadableValueImportTest::isVaughn)
            .map(source -> cell(source.get("title")))
            .findFirst()
            .orElseThrow();
      }
    };

    private final UUID guid;
    private final String column;
    private final String table;
    private final String entryTable;
    private final String owner;

    TextList(
        @NotNull UUID guid,
        @NotNull String column,
        @NotNull String table,
        @NotNull String entryTable,
        @NotNull String owner) {
      this.guid = guid;
      this.column = column;
      this.table = table;
      this.entryTable = entryTable;
      this.owner = owner;
    }

    /**
     * Finds the cell of the text id an entry names.
     *
     * @param root the catalogue tree
     * @return the mutable cell
     */
    @NotNull
    abstract ObjectNode textCell(@NotNull ObjectNode root);

    @NotNull
    private static ObjectNode cell(@NotNull JsonNode node) {
      return (ObjectNode) node;
    }

    @NotNull
    private static JsonNode first(@NotNull JsonNode list) {
      return P4kReducedRecords.value(P4kReducedRecords.value(list).get(0));
    }

    @NotNull
    private static JsonNode firstPerk(@NotNull ObjectNode root) {
      ObjectNode row =
          P4kReducedRecords.row(root, "definitions.reputationPerks", GUID, PERKS.toString());
      return P4kReducedRecords.value(first(row.get("perks")).get("perk"));
    }
  }

  @ParameterizedTest
  @EnumSource(TextList.class)
  void theStoredEntriesStayUnattested_andAreReported_whenTheTablesLackATextOfOne(
      @NotNull TextList list) {
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    final List<String> before = entries(list.table, list.guid, list.entryTable, list.owner);
    assertThat(attestedEntries(list.table, list.guid, list.entryTable, list.owner)).isPositive();
    list.textCell(root).put("value", "text:0:@krt_missing");

    assertReported(root, list.guid, list.column);

    assertThat(entries(list.table, list.guid, list.entryTable, list.owner))
        .isNotEmpty()
        .isEqualTo(before);
    assertThat(attestedEntries(list.table, list.guid, list.entryTable, list.owner)).isZero();
  }

  /** What keeps the catalogue from giving the recipe or the dismantle returns whole. */
  private enum RecipeGap {
    RESOURCE(
        List.of("ingredients", "requirement_groups", "dismantle_returns"),
        root -> setState(P4kReducedRecords.meaning(casing(root)), "resourceGuid", UNREADABLE)),
    QUANTITY(
        List.of("requirement_groups", "dismantle_returns"),
        root -> setState(P4kReducedRecords.meaning(casing(root)), "quantityScu", UNREADABLE)),
    MISSING_COST(
        List.of("requirement_groups", "dismantle_returns"),
        root -> {
          ObjectNode casing = casing(root);
          P4kReducedRecords.costs(tier(root)).removeIf(cost -> cost == casing);
        }),
    UNKNOWN_COST_KIND(
        List.of("requirement_groups", "dismantle_returns"),
        root -> P4kReducedRecords.meaning(casing(root)).put("type", UNKNOWN_KIND)),
    UNKNOWN_RANGE_KIND(
        List.of("requirement_groups", "dismantle_returns"),
        root -> lastRange(root).put("kind", UNKNOWN_KIND)),
    UNLISTED_STAT(
        List.of("requirement_groups"),
        root -> P4kReducedRecords.rows(root, "definitions.gameplayProperties").removeAll()),
    UNLISTED_PROCESS(
        List.of("dismantle_time_seconds", "dismantle_efficiency", "dismantle_returns"),
        root -> P4kReducedRecords.rows(root, "definitions.dismantleProcesses").removeAll()),
    EXCLUSION_LIST(
        List.of("dismantle_returns"),
        root -> setState(globals(root), "dismantleBlacklistResources", UNREADABLE)),
    EXCLUDED_RESOURCE(
        List.of("dismantle_returns"),
        root ->
            ((ArrayNode) P4kReducedRecords.value(globals(root).get("dismantleBlacklistResources")))
                .add("Aurora")),
    CRAFTING_ROW(
        List.of("dismantle_returns"),
        root -> {
          ArrayNode rows = P4kReducedRecords.rows(root, "configurations.craftingGlobal");
          rows.removeAll();
          rows.addNull();
        });

    private final List<String> columns;
    private final Consumer<ObjectNode> change;

    RecipeGap(@NotNull List<String> columns, @NotNull Consumer<ObjectNode> change) {
      this.columns = columns;
      this.change = change;
    }

    @NotNull
    private static ObjectNode tier(@NotNull ObjectNode root) {
      return P4kReducedRecords.blueprintTiers(root, ARMS).getFirst();
    }

    @NotNull
    private static ObjectNode casing(@NotNull ObjectNode root) {
      return P4kReducedRecords.cost(tier(root), 0, 0);
    }

    /**
     * Finds the last range of the first modifier of the blueprint, after a copy of it.
     *
     * @param root the catalogue tree
     * @return the mutable range
     */
    @NotNull
    private static ObjectNode lastRange(@NotNull ObjectNode root) {
      ArrayNode ranges =
          P4kReducedRecords.costs(tier(root))
              .valueStream()
              .map(cost -> P4kReducedRecords.value(cost.get("context")).get("modifiers"))
              .flatMap(modifiers -> P4kReducedRecords.value(modifiers).valueStream())
              .map(modifier -> P4kReducedRecords.value(modifier).get("ranges"))
              .map(P4kReducedRecords::value)
              .filter(list -> !list.isEmpty())
              .map(ArrayNode.class::cast)
              .findFirst()
              .orElseThrow();
      ranges.add(ranges.get(0).deepCopy());
      return (ObjectNode) P4kReducedRecords.value(ranges.get(ranges.size() - 1));
    }

    @NotNull
    private static ObjectNode globals(@NotNull ObjectNode root) {
      return (ObjectNode) P4kReducedRecords.rows(root, "configurations.craftingGlobal").get(0);
    }
  }

  @ParameterizedTest
  @EnumSource(RecipeGap.class)
  void aBlueprintKeepsItsRecipeAndReturnsWhole_andReportsThem_whenOneOfTheirCellsCannotBeRead(
      @NotNull RecipeGap gap) {
    Blueprint blueprint = new Blueprint();
    blueprint.setScwikiUuid(UUID.randomUUID());
    blueprint.setScwikiKey(ARMS_KEY);
    blueprintRepository.save(blueprint);
    runs.apply(P4kTestCatalogues.fixtureBytes(), true);
    final P4kBlueprintRecipe recipe = P4kBlueprintRecipe.stored(blueprint);
    final List<P4kBlueprintRecipe.Return> returns = P4kBlueprintRecipe.storedReturns(blueprint);
    assertThat(recipe).isNotNull();
    assertThat(returns).isNotEmpty();
    ObjectNode root = P4kTestCatalogues.tree();
    gap.change.accept(root);

    assertReported(root, ARMS, gap.columns.toArray(String[]::new));

    assertThat(P4kBlueprintRecipe.stored(blueprint)).isEqualTo(recipe);
    assertThat(P4kBlueprintRecipe.storedReturns(blueprint)).isEqualTo(returns);
    assertThat(gap.columns.stream().map(column -> new Column("blueprint", column, ARMS)))
        .noneMatch(Column::isAttested);
  }

  @Test
  void aKindOfCostTheBasetoolDoesNotKnow_isNamedWithItsBlueprint_andGivesANewOneNoRecipe() {
    ObjectNode root = P4kTestCatalogues.tree();
    RecipeGap.UNKNOWN_COST_KIND.change.accept(root);
    byte[] catalogue = P4kTestCatalogues.bytes(root);
    List<P4kImportChange> previewed = runs.previewWithReport(catalogue).changes();

    UUID runId = runs.apply(catalogue, true).runId();

    for (List<P4kImportChange> report :
        List.of(previewed, P4kImportRuns.report(changeRepository, runId))) {
      assertThat(report)
          .filteredOn(change -> UNKNOWN_KIND.equals(change.getNewValue()))
          .extracting(P4kImportChange::getGuid, P4kImportChange::getFieldName)
          .containsExactly(tuple(ARMS, P4kBlueprintRecipeReader.COST_KIND_FIELD));
      assertThat(unreadable(report, ARMS))
          .containsExactlyInAnyOrder("requirement_groups", "dismantle_returns");
    }
    assertThat(new Column("blueprint", "produced_item_guid", ARMS).value()).isNotNull();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM blueprint_requirement_group g"
                    + " JOIN blueprint b ON b.id = g.blueprint_id WHERE b.p4k_uuid = ?",
                Long.class,
                ARMS))
        .isZero();
  }

  @ParameterizedTest
  @CsvSource({
    "projections.contracts, b74ed677-1f03-4e8e-abed-8896d3bc0e2d, reputationGains, amount, '\"a\"',"
        + " game_contract, reputation_gains, game_contract_reputation_gain, contract_id",
    "projections.contracts, b74ed677-1f03-4e8e-abed-8896d3bc0e2d, standingRequirements, exclude,"
        + " 5, game_contract, standing_requirements, game_contract_standing_requirement,"
        + " contract_id",
    "projections.contracts, b74ed677-1f03-4e8e-abed-8896d3bc0e2d, pickupPlaces, objectType, 5,"
        + " game_contract, pickup_places, game_contract_pickup_place, contract_id",
    "contractScenarios, 197edd18-dfd6-4ad4-b061-88cf56632e3c, factionRewardTiers,"
        + " pointsAsPercent, 5, game_contract_scenario, tiers, game_contract_scenario_tier,"
        + " scenario_id",
    "definitions.reputationPerks, 3d1543be-bfb7-471e-b985-ef34a7a711b0, perks, perk, 5,"
        + " reputation_perk_list, perks, reputation_perk, reputation_perk_list_id",
    "definitions.blueprintPools, 6876ee7a-114b-4414-9af1-bfdcdd303204, blueprintRewards, weight,"
        + " true, blueprint_pool, slots, blueprint_pool_slot, pool_id",
    "projections.contracts, 4b81da93-cc6b-04f2-4557-d5417582ad90, fixedRewards, currency, 17,"
        + " game_contract, fixed_rewards, game_contract_fixed_reward, contract_id",
    "projections.contracts, b74ed677-1f03-4e8e-abed-8896d3bc0e2d, pickupPlaces, objectType, 65,"
        + " game_contract, pickup_places, game_contract_pickup_place, contract_id",
    "projections.contracts, b74ed677-1f03-4e8e-abed-8896d3bc0e2d, blueprintRewards, source, 65,"
        + " game_contract, blueprint_rewards, game_contract_blueprint_reward, contract_id",
    "projections.contracts, b74ed677-1f03-4e8e-abed-8896d3bc0e2d, standingRequirements, level, 33,"
        + " game_contract, standing_requirements, game_contract_standing_requirement,"
        + " contract_id",
    "contractScenarios, 197edd18-dfd6-4ad4-b061-88cf56632e3c, factionRewardTiers,"
        + " progressions/completionType, 65, game_contract_scenario, tiers,"
        + " game_contract_scenario_tier, scenario_id",
    "definitions.reputationPerks, 3d1543be-bfb7-471e-b985-ef34a7a711b0, perks, perk/sourceType,"
        + " 256, reputation_perk_list, perks, reputation_perk, reputation_perk_list_id",
    "definitions.reputationPerks, 3d1543be-bfb7-471e-b985-ef34a7a711b0, perks, perk/name, 256,"
        + " reputation_perk_list, perks, reputation_perk, reputation_perk_list_id"
  })
  void theStoredEntriesStayUnattested_andAreReported_whenAValueOfOneCannotBeStored(
      @NotNull String dataset,
      @NotNull UUID guid,
      @NotNull String list,
      @NotNull String field,
      @NotNull String value,
      @NotNull String table,
      @NotNull String column,
      @NotNull String entryTable,
      @NotNull String owner) {
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    final List<String> before = entries(table, guid, entryTable, owner);
    assertThat(attestedEntries(table, guid, entryTable, owner)).isPositive();
    ObjectNode row = P4kReducedRecords.row(root, dataset, GUID, guid.toString());
    JsonNode entry = TextList.first(row.get(list));
    int last = field.lastIndexOf('/');
    JsonNode holder =
        last < 0 ? entry : P4kReducedRecords.value(entry.get(field.substring(0, last)));
    ((ObjectNode) (holder.isArray() ? P4kReducedRecords.value(holder.get(0)) : holder))
        .set(field.substring(last + 1), JsonMapper.shared().readTree(P4kCells.cell(json(value))));

    assertReported(root, guid, column);

    assertThat(entries(table, guid, entryTable, owner)).isNotEmpty().isEqualTo(before);
    assertThat(attestedEntries(table, guid, entryTable, owner)).isZero();
  }

  /**
   * Reads what a test puts into a cell.
   *
   * @param value a JSON value, or a number of two or more digits for a text of that many characters
   * @return the JSON value
   */
  @NotNull
  private static String json(@NotNull String value) {
    return value.length() > 1 && value.chars().allMatch(Character::isDigit)
        ? '"' + "x".repeat(Integer.parseInt(value)) + '"'
        : value;
  }

  /**
   * Builds the fixture with five cells of the player ship that cannot be read.
   *
   * @return the catalogue tree
   */
  @NotNull
  private static ObjectNode unreadableShip() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode ship = P4kReducedRecords.ship(root, P4kTestCatalogues.PLAYER_SHIP);
    for (String cell : List.of("mass", "hullHealth", "role", "itemPortTags")) {
      setState(ship, cell, UNREADABLE);
    }
    setState(P4kReducedRecords.cargo(root, P4kTestCatalogues.PLAYER_SHIP), "scu", UNREADABLE);
    return root;
  }

  /**
   * Puts a cell without a value in place of one of a row.
   *
   * @param row the row
   * @param path the path of the cell in the row
   * @param state the state of the new cell
   */
  private static void setState(
      @NotNull ObjectNode row, @NotNull String path, @NotNull String state) {
    int last = path.lastIndexOf('/');
    ObjectNode holder =
        last < 0 ? row : (ObjectNode) P4kReducedRecords.value(row.get(path.substring(0, last)));
    holder.set(path.substring(last + 1), P4kCells.withState(state));
  }

  /**
   * Previews and applies a catalogue and checks that both report the unreadable columns of a
   * record.
   *
   * @param root the catalogue tree
   * @param guid the record's GUID
   * @param columns the columns
   */
  private void assertReported(
      @NotNull ObjectNode root, @NotNull UUID guid, @NotNull String... columns) {
    byte[] catalogue = P4kTestCatalogues.bytes(root);
    assertThat(unreadable(runs.previewWithReport(catalogue).changes(), guid))
        .containsExactlyInAnyOrder(columns);

    UUID runId = runs.apply(catalogue, false).runId();

    assertThat(unreadable(P4kImportRuns.report(changeRepository, runId), guid))
        .containsExactlyInAnyOrder(columns);
  }

  @NotNull
  private static List<String> unreadable(
      @NotNull List<P4kImportChange> changes, @NotNull UUID guid) {
    return changes.stream()
        .filter(change -> guid.equals(change.getGuid()))
        .filter(change -> UNREADABLE.equals(change.getNewValue()))
        .map(P4kImportChange::getFieldName)
        .toList();
  }

  /**
   * Finds the first reputation gain that names the United Wayfarers Club.
   *
   * @param root the catalogue tree
   * @return the gain
   */
  @NotNull
  private static JsonNode wayfarersGain(@NotNull ObjectNode root) {
    return StreamSupport.stream(P4kReducedRecords.rows(root, CONTRACTS).spliterator(), false)
        .map(contract -> P4kReducedRecords.value(contract.get("reputationGains")))
        .flatMap(gains -> gains.values().stream())
        .map(P4kReducedRecords::value)
        .filter(gain ->
            WAYFARERS
                .toString()
                .equals(P4kReducedRecords.value(gain.get("factionReputationGuid")).asString()))
        .findFirst()
        .orElseThrow();
  }

  private static boolean isVaughn(@NotNull JsonNode row) {
    JsonNode pool = P4kReducedRecords.value(row.get("pool"));
    return VAUGHN.toString().equals(P4kReducedRecords.value(pool.get(GUID)).asString());
  }

  /**
   * Reads the entries a row owns, in their order and without their origins.
   *
   * @param table the row's table
   * @param guid the row's GUID
   * @param entryTable the table of the entries
   * @param owner the column naming the row
   * @return the entries as JSON
   */
  @NotNull
  private List<String> entries(
      @NotNull String table,
      @NotNull UUID guid,
      @NotNull String entryTable,
      @NotNull String owner) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT (to_jsonb(e) - 'p4k_value_origin')::text FROM %s e JOIN %s r ON r.id = e.%s"
                .formatted(entryTable, table, owner)
            + " WHERE r.p4k_uuid = ? ORDER BY 1",
        String.class,
        guid);
  }

  /**
   * Counts the entries of a row that carry an origin.
   *
   * @param table the row's table
   * @param guid the row's GUID
   * @param entryTable the table of the entries
   * @param owner the column naming the row
   * @return the number of attested entries
   */
  private long attestedEntries(
      @NotNull String table,
      @NotNull UUID guid,
      @NotNull String entryTable,
      @NotNull String owner) {
    entityManager.flush();
    return jdbc.queryForObject(
        "SELECT count(e.p4k_value_origin) FROM %s e JOIN %s r ON r.id = e.%s WHERE r.p4k_uuid = ?"
            .formatted(entryTable, table, owner),
        Long.class,
        guid);
  }

  /** One stored column of the row of a GUID. */
  private final class Column {

    private final String table;
    private final String name;
    private final UUID guid;

    private Column(@NotNull String table, @NotNull String name, @NotNull UUID guid) {
      this.table = table;
      this.name = name;
      this.guid = guid;
    }

    /**
     * Reads the stored value.
     *
     * @return the value as text, or {@code null}
     */
    @Nullable
    private String value() {
      entityManager.flush();
      return jdbc.queryForObject(
          "SELECT %s::text FROM %s WHERE p4k_uuid = ?".formatted(name, table), String.class, guid);
    }

    /**
     * Whether the stored row attests an origin for the column.
     *
     * @return {@code true} for an attested column
     */
    private boolean isAttested() {
      entityManager.flush();
      return Boolean.TRUE.equals(
          jdbc.queryForObject(
              "SELECT jsonb_exists(p4k_value_origins, ?) FROM %s WHERE p4k_uuid = ?"
                  .formatted(table),
              Boolean.class,
              name,
              guid));
    }
  }
}
