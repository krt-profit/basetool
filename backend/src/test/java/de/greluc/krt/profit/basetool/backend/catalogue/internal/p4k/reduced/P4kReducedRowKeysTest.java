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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKindCompleteness;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kUnreadKey;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** The rows whose key cannot be read, and the completeness they leave (REQ-P4K-003). */
class P4kReducedRowKeysTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();
  private static final P4kKindCompleteness COMPLETE =
      new P4kKindCompleteness(P4kKindCompleteness.COMPLETE, null);

  private static final String GUID = "00335844-8889-4c40-b4c5-e4d8496838cf";

  private final P4kReducedRowKeys keys = new P4kReducedRowKeys();

  @Test
  void readableKeys_leaveTheHeadAsItIs() {
    P4kCatalogueHead head = head(P4kKind.ITEM.getCatalogueField());
    keys.accept(P4kReducedItems.DEFINITIONS, row().put("guid", GUID));

    assertThat(keys.narrow(head)).isSameAs(head);
  }

  @ParameterizedTest
  @CsvSource({
    "definitions.manufacturers,guid,manufacturers",
    "items,guid,items",
    "definitions.items,guid,items",
    "definitions.items,guid,cargoContainers",
    "configurations.shieldGenerators,ownerGuid,items",
    "configurations.vehicleArmor,ownerGuid,vehicleArmor",
    "configurations.resourceContainers,ownerGuid,fuelTanks",
    "configurations.miningLasers,ownerGuid,miningLasers",
    "configurations.explosives,ownerGuid,missiles",
    "configurations.bombs,ownerGuid,missiles",
    "configurations.resourceComponents,ownerGuid,signatures",
    "configurations.itemPorts,ownerGuid,itemPorts",
    "configurations.facilities,ownerGuid,cargoGrids",
    "definitions.ammoDefinitions,recordIndex,items",
    "definitions.damageResistanceMacros,source.guid,items",
    "projections.shipBaseFacts,shipGuid,ships",
    "placements.facilityInstances,shipRecordIndex,cargoContainers",
    "projections.commodityPresentation,commodityGuid,commodities",
    "projections.resourceGroupParents,guid,resourceGroups",
    "definitions.starmapTypes,guid,starmapObjects",
    "placements.starmapPlacements,objectGuid,starmapObjects",
    "definitions.blueprints,guid,blueprints",
    "definitions.blueprints,recordIndex,blueprints",
    "configurations.blueprintTiers,blueprint.recordIndex,blueprints",
    "projections.blueprintPresentation,blueprint.recordIndex,blueprints",
    "definitions.gameplayProperties,guid,blueprints",
    "definitions.gameplayProperties,className,blueprints",
    "definitions.dismantleProcesses,guid,blueprints",
    "definitions.blueprintCategories,guid,blueprintCategories",
    "configurations.cargoLoadingGlobals,guid,cargoLoadingRules",
    "configurations.shopCommodityGlobals,guid,cargoLoadingRules",
    "definitions.resourceTypes,guid,resourceTypes",
    "shops,key,shops",
    "paints,itemGuid,paints",
    "definitions.blueprintPools,guid,blueprintPools",
    "projections.blueprintPoolWeights,pool.guid,blueprintPools",
    "declarations.blueprintRewardSources,pool.guid,blueprintPools",
    "projections.contracts,guid,contracts",
    "projections.contracts,guid,earnedScopes",
    "projections.missionTitles,contract,contracts",
    "contractScenarios,guid,contractScenarios",
    "definitions.factions,guid,factions",
    "definitions.factionReputations,guid,factionReputations",
    "definitions.reputationStandings,guid,reputationStandings",
    "definitions.reputationScopes,guid,reputationScopes",
    "definitions.reputationContexts,guid,reputationContexts",
    "definitions.reputationPerks,guid,reputationPerks"
  })
  void aRowWithoutAReadableKey_makesWhatIsBuiltFromItsDatasetPartial_andIsCounted(
      @NotNull String path, @NotNull String field, @NotNull String catalogueField) {
    keys.accept(path, row());

    P4kCatalogueHead narrowed = keys.narrow(head(catalogueField));

    assertThat(narrowed.isComplete(catalogueField)).isFalse();
    assertThat(narrowed.isEmpty(catalogueField)).isFalse();
    assertThat(narrowed.unreadKeys())
        .extracting(P4kUnreadKey::dataset, P4kUnreadKey::field)
        .contains(tuple(path, field));
  }

  @ParameterizedTest
  @CsvSource(
      quoteCharacter = '`',
      value = {
        "definitions.blueprints, recordIndex, blueprints, `{\"recordIndex\":7}`",
        "projections.contracts, source, contracts, `{\"source\":{\"recordIndex\":7}}`"
      })
  void aNumberSeveralRecordsState_countsEachOfThem(
      @NotNull String path,
      @NotNull String field,
      @NotNull String catalogueField,
      @NotNull String row) {
    for (int copy = 0; copy < 3; copy++) {
      ObjectNode one = (ObjectNode) MAPPER.readTree(row);
      keys.accept(path, one.put("guid", GUID).put("shipGuid", GUID).put("debugName", "Haul"));
    }

    P4kCatalogueHead narrowed = keys.narrow(head(catalogueField));

    assertThat(narrowed.isComplete(catalogueField)).isFalse();
    assertThat(narrowed.unreadKeys())
        .extracting(P4kUnreadKey::dataset, P4kUnreadKey::field, P4kUnreadKey::rows)
        .containsExactly(tuple(path, field, 3));
  }

  @ParameterizedTest
  @CsvSource(
      quoteCharacter = '`',
      value = {"`{\"shipRecordIndex\":7}`, 2", "`{\"shipRecordIndex\":\"seven\"}`, 2"})
  void aShipsNumberThatJoinsNothing_isCounted_andLeavesTheShipsComplete(
      @NotNull String row, int rows) {
    for (int ship = 0; ship < rows; ship++) {
      keys.accept(
          P4kReducedShips.BASE_FACTS,
          ((ObjectNode) MAPPER.readTree(row)).put("shipGuid", UUID.randomUUID().toString()));
    }

    P4kCatalogueHead narrowed = keys.narrow(head("ships"));

    assertThat(narrowed.isComplete("ships")).isTrue();
    assertThat(narrowed.unreadKeys())
        .extracting(P4kUnreadKey::dataset, P4kUnreadKey::field, P4kUnreadKey::rows)
        .containsExactly(tuple(P4kReducedShips.BASE_FACTS, "shipRecordIndex", rows));
  }

  @Test
  void theTiersOfABlueprint_mayShareItsRecordNumber() {
    ObjectNode tier = row();
    tier.putObject("blueprint").put("recordIndex", 7);
    keys.accept(P4kReducedBlueprints.TIERS, tier);
    keys.accept(P4kReducedBlueprints.TIERS, tier);

    assertThat(keys.narrow(head(P4kCatalogue.PAINTS)).unreadKeys()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"unreadable", "invalid", "unsupported", "absent", "null"})
  void aKeyCellWithoutAValue_namesNoRecord(@NotNull String state) {
    ObjectNode row = row();
    row.set("ownerGuid", P4kCells.withState(state));
    keys.accept(P4kReducedItemStats.Paths.DURABILITY, row);
    keys.accept(P4kReducedItemStats.Paths.DURABILITY, row);

    assertThat(keys.narrow(head(P4kCatalogue.PAINTS)).unreadKeys())
        .containsExactly(
            new P4kUnreadKey(P4kKind.ITEM, P4kReducedItemStats.Paths.DURABILITY, "ownerGuid", 2));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "1-2-3-4-5", "Aurora"})
  void aTextThatIsNoGuid_namesNoRecord(@NotNull String text) {
    ObjectNode macro = row();
    macro.putObject("source").put("guid", text);
    keys.accept(P4kReducedItems.DEFINITIONS, row().put("guid", text));
    keys.accept(P4kReducedItemStats.Paths.DURABILITY, row().put("ownerGuid", text));
    keys.accept(P4kReducedItemStats.Paths.RESISTANCE_MACROS, macro);

    assertThat(keys.narrow(head(P4kCatalogue.PAINTS)).unreadKeys())
        .containsExactlyInAnyOrder(
            new P4kUnreadKey(P4kKind.ITEM, P4kReducedItems.DEFINITIONS, "guid", 1),
            new P4kUnreadKey(P4kKind.ITEM, P4kReducedItemStats.Paths.DURABILITY, "ownerGuid", 1),
            new P4kUnreadKey(
                P4kKind.ITEM, P4kReducedItemStats.Paths.RESISTANCE_MACROS, "source.guid", 1));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "1-2-3-4-5", "Aurora"})
  void aTextThatIsNoGuid_namesNoPaintContractFactionOrPool(@NotNull String text) {
    ObjectNode pool = row();
    pool.putObject("pool").put("guid", text);
    keys.accept(P4kReducedListings.PAINTS, row().put("itemGuid", text));
    keys.accept(P4kReducedContracts.CONTRACTS, row().put("guid", text).put("debugName", "Haul"));
    keys.accept(
        P4kReducedGameFactions.FACTIONS, row().put("guid", text).put("className", "Hurston"));
    keys.accept(P4kReducedBlueprintPools.WEIGHTS, pool);

    assertThat(keys.narrow(head(P4kCatalogue.PAINTS)).unreadKeys())
        .containsExactlyInAnyOrder(
            new P4kUnreadKey(P4kKind.ITEM, P4kReducedListings.PAINTS, "itemGuid", 1),
            new P4kUnreadKey(P4kKind.CONTRACT, P4kReducedContracts.CONTRACTS, "guid", 1),
            new P4kUnreadKey(P4kKind.GAME_FACTION, P4kReducedGameFactions.FACTIONS, "guid", 1),
            new P4kUnreadKey(
                P4kKind.BLUEPRINT_POOL, P4kReducedBlueprintPools.WEIGHTS, "pool.guid", 1));
  }

  @Test
  void aSubContractWithoutAReadableGuid_isNotTakenForItsContract() {
    keys.accept(P4kReducedContracts.CONTRACTS, row().put("guid", GUID).put("debugName", "Haul"));
    assertThat(keys.narrow(head(P4kCatalogue.PAINTS)).unreadKeys()).isEmpty();
    ObjectNode sub = row().put("guid", GUID).put("debugName", "Haul");
    sub.set("subContractGuid", P4kCells.withState("unreadable"));

    keys.accept(P4kReducedContracts.CONTRACTS, sub);
    keys.accept(P4kReducedContracts.CONTRACTS, sub.deepCopy().put("subContractGuid", "no-guid"));

    assertThat(keys.narrow(head(P4kCatalogue.PAINTS)).unreadKeys())
        .containsExactly(
            new P4kUnreadKey(P4kKind.CONTRACT, P4kReducedContracts.CONTRACTS, "guid", 2));
  }

  @ParameterizedTest
  @CsvSource({
    "locations, 5, true",
    "locationRedirects, 5, true",
    "locations, '[null]', true",
    "locations, '[{\"location\":5}]', true",
    "locations, '[{\"location\":null}]', false",
    "locations, '[]', false"
  })
  void anInventoryRowWithAnEntryThatNamesNoObject_makesTheRegistrationsPartial(
      @NotNull String list, @NotNull String entries, boolean unread) {
    ObjectNode row = row();
    row.set(list, MAPPER.readTree(entries));

    keys.accept(P4kReducedStorage.INVENTORIES, row);

    P4kCatalogueHead narrowed = keys.narrow(head(P4kCatalogue.STORAGE_REGISTRATIONS));
    assertThat(narrowed.unreadKeys())
        .extracting(P4kUnreadKey::field)
        .isEqualTo(unread ? List.of(list) : List.of());
    assertThat(narrowed.isComplete(P4kCatalogue.STORAGE_REGISTRATIONS)).isEqualTo(!unread);
  }

  @ParameterizedTest
  @ValueSource(strings = {"5", "{\"/debugName\":5}"})
  void aContractWhoseKeyHasAnUnreadableMarker_isCounted(@NotNull String origins) {
    ObjectNode row = row().put("guid", GUID).put("debugName", "Haul");
    row.set("fieldOrigins", MAPPER.readTree(origins));

    keys.accept(P4kReducedContracts.CONTRACTS, row);

    assertThat(keys.narrow(head(P4kCatalogue.PAINTS)).unreadKeys())
        .containsExactly(
            new P4kUnreadKey(P4kKind.CONTRACT, P4kReducedContracts.CONTRACTS, "fieldOrigins", 1));
  }

  @ParameterizedTest
  @CsvSource({
    "definitions.manufacturers,className",
    "items,className",
    "ships,className",
    "definitions.commodities,className",
    "definitions.resourceGroups,className",
    "definitions.starmapObjects,className",
    "definitions.starmapObjects,recordPath",
    "definitions.blueprints,className",
    "definitions.blueprintCategories,className",
    "configurations.cargoLoadingGlobals,className"
  })
  void aStoredNameOfAnotherForm_isCounted_butNotOneTheRowLacks(
      @NotNull String path, @NotNull String field) {
    keys.accept(path, row().put("guid", GUID).put("recordIndex", 1));
    assertThat(keys.narrow(head(P4kCatalogue.PAINTS)).unreadKeys()).isEmpty();

    keys.accept(path, row().put("guid", GUID).put("recordIndex", 2).put(field, 5));

    assertThat(keys.narrow(head(P4kCatalogue.PAINTS)).unreadKeys())
        .extracting(P4kUnreadKey::dataset, P4kUnreadKey::field, P4kUnreadKey::rows)
        .containsExactly(tuple(path, field, 1));
  }

  @Test
  void aRowThatIsNoObject_lacksEvenTheKeysARowMayLeaveOut() {
    keys.accept(P4kReducedListings.STORE_SLUGS, MAPPER.readTree("5"));

    assertThat(keys.narrow(head(P4kCatalogue.PAINTS)).unreadKeys())
        .extracting(P4kUnreadKey::field)
        .contains(P4kReducedListings.SHIP_GUID);
  }

  @ParameterizedTest
  @ValueSource(strings = {"definitions.starmapAmenities", "definitions.jurisdictions"})
  void aNamedRowWithoutAGuid_isCounted_andLeavesTheObjectsThatLinkToItComplete(
      @NotNull String path) {
    String objects = P4kKind.STARMAP_OBJECT.getCatalogueField();
    keys.accept(path, row());

    P4kCatalogueHead narrowed = keys.narrow(head(objects));

    assertThat(narrowed.isComplete(objects)).isTrue();
    assertThat(narrowed.unreadKeys())
        .containsExactly(new P4kUnreadKey(P4kKind.STARMAP_OBJECT, path, "guid", 1));
  }

  @Test
  void whatIsBuiltFromOtherDatasets_staysComplete() {
    keys.accept(P4kReducedMiningLasers.LASERS, row());

    P4kCatalogueHead narrowed =
        keys.narrow(head(P4kCatalogue.MINING_LASERS, P4kCatalogue.FUEL_TANKS));

    assertThat(narrowed.isComplete(P4kCatalogue.FUEL_TANKS)).isTrue();
    assertThat(narrowed.isComplete(P4kCatalogue.MINING_LASERS)).isFalse();
  }

  @NotNull
  private static ObjectNode row() {
    return MAPPER.createObjectNode();
  }

  @NotNull
  private static P4kCatalogueHead head(@NotNull String... complete) {
    Map<String, P4kKindCompleteness> completeness = new HashMap<>();
    for (String field : complete) {
      completeness.put(field, COMPLETE);
    }
    return new P4kCatalogueHead(null, null, completeness, true);
  }
}
