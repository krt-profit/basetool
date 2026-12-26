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
import static org.assertj.core.api.InstanceOfAssertFactories.STRING;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialExternalAlias;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialExternalAliasRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialExternalAliasSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RsiProductionStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A preview reports what the APPLY of the same catalogue does (REQ-P4K-007): every report row with
 * its values, every count and every sweep, also where a later step of the run depends on what an
 * earlier one writes.
 */
@SpringBootTest
@Transactional
class P4kPreviewParityImportTest {

  private static final UUID BASE = UUID.fromString("0f000000-0000-4000-8000-0000000fa001");
  private static final UUID EDITION = UUID.fromString("0f000000-0000-4000-8000-0000000fa002");
  private static final UUID OTHER = UUID.fromString("0f000000-0000-4000-8000-0000000fa003");
  private static final UUID MAKER = UUID.fromString("0f000000-0000-4000-8000-0000000fa004");
  private static final UUID SECOND_MAKER = UUID.fromString("0f000000-0000-4000-8000-0000000fa005");

  /** Two GUIDs the catalogue does not list. */
  private static final UUID DEPARTED = UUID.fromString("0f000000-0000-4000-8000-0000000fa0f1");

  private static final UUID DEPARTED_TWIN = UUID.fromString("0f000000-0000-4000-8000-0000000fa0f2");

  private static final UUID AEGIS = UUID.fromString("cf4a74bf-eb2c-462a-9b78-f7f2724c31d2");

  /** The starmap object a shop of the fixture belongs to. */
  private static final UUID NEW_BABBAGE = UUID.fromString("122e8057-831d-4517-a23b-0eb8382b90a2");

  /** The fixture's blueprint of a piece of light armour. */
  private static final UUID ARMS_BLUEPRINT =
      UUID.fromString("0037f308-adfc-4c4e-994f-cd477e895aab");

  private static final UUID NEW_BLUEPRINT = UUID.fromString("0f000000-0000-4000-8000-0000000fa0e3");
  private static final UUID OTHER_BLUEPRINT =
      UUID.fromString("0f000000-0000-4000-8000-0000000fa0e4");
  private static final String NEW_KEY = "BP_CRAFT_parity";

  private static final UUID FORMER_GROUP = UUID.fromString("0f000000-0000-4000-8000-0000000fa0e1");
  private static final UUID GROUP = UUID.fromString("0f000000-0000-4000-8000-0000000fa0e2");

  /** The fixture's blueprint category no blueprint is in. */
  private static final UUID OTHER_CATEGORY =
      UUID.fromString("0c11afd4-2287-43fb-8da9-1b6673ac8e1b");

  private static final UUID PARITY_TYPE = UUID.fromString("0f000000-0000-4000-8000-0000000fa0c1");
  private static final UUID PARITY_COMMODITY =
      UUID.fromString("0f000000-0000-4000-8000-0000000fa0c2");

  /** The kinds whose rows keep the class name they have, or have none. */
  private static final Set<P4kKind> KEEPS_CLASS_NAME =
      Set.of(
          P4kKind.MANUFACTURER,
          P4kKind.ITEM,
          P4kKind.COMMODITY,
          P4kKind.BLUEPRINT,
          P4kKind.RESOURCE_GROUP);

  private static final String BASE_CLASS = "TEST_Parity_Base";
  private static final String EDITION_CLASS = "TEST_Parity_Edition";
  private static final String OTHER_CLASS = "TEST_Parity_Other";
  private static final String BASE_NAME = "Parity Test Ship";
  private static final String OTHER_NAME = "Parity Other Ship";
  private static final String MAKER_NAME = "Parity Shipworks";
  private static final String MAKER_CODE = "PRTY";
  private static final String CONCEPT_NAME = "Quellwolke";
  private static final int CONCEPT_ID = 990_201;
  private static final int TWIN_ID = 990_202;
  private static final int UEX_ID = 990_203;

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobs;
  @Autowired private P4kImportChangeRepository changes;
  @Autowired private ShipTypeRepository ships;
  @Autowired private ShipTypeRsiIdentityRepository identities;
  @Autowired private ManufacturerRepository manufacturers;
  @Autowired private GameItemRepository items;
  @Autowired private BlueprintRepository blueprints;
  @Autowired private MaterialRepository materials;
  @Autowired private MaterialCategoryRepository categories;
  @Autowired private MaterialExternalAliasRepository aliases;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobs);
  }

  @Test
  void aRunMovingMergingAndMarkingShips_isPreviewedInFull() {
    Manufacturer aegis = maker("Aegis Dynamics", "AEG", AEGIS);
    Manufacturer maker = maker(MAKER_NAME, MAKER_CODE, MAKER);
    ship(
        BASE_NAME,
        row -> {
          row.setP4kUuid(DEPARTED);
          row.setClassName("TEST_Parity_Old");
          row.setManufacturer(aegis);
        });
    ship(
        OTHER_NAME,
        row -> {
          row.setP4kUuid(OTHER);
          row.setClassName(OTHER_CLASS);
          row.setManufacturer(maker);
        });
    ship("Other Ship", _ -> {});
    ship(
        "Parity Departed Twin",
        row -> {
          row.setGameName(OTHER_NAME);
          row.setP4kUuid(DEPARTED_TWIN);
          row.setClassName("TEST_Parity_Departed");
        });
    override(ship(CONCEPT_NAME, _ -> {}), ConceptOverride.FLIGHT_READY);
    ObjectNode root = catalogue();
    P4kReducedRecords.manufacturer(root, AEGIS).put("code", "AEGS");
    pledge(root, CONCEPT_ID, CONCEPT_NAME, "AEGS");
    pledge(root, TWIN_ID, "Other Ship", MAKER_CODE);
    pledge(root, UEX_ID, "Parity Unknown Concept", "AEGS");

    List<String> report = assertPreviewAgrees(root);

    assertThat(report)
        .anyMatch(row -> row.startsWith("SHIP MERGED"))
        .anyMatch(row -> row.startsWith("SHIP CHANGED " + BASE_CLASS + " p4k_uuid"))
        .anyMatch(row -> row.startsWith("SHIP CONCEPT_OVERRIDE_CONTRADICTED"))
        .anyMatch(row -> row.startsWith("SHIP_PLEDGE ADDED"))
        .noneMatch(row -> row.startsWith("SHIP VANISHED"));
  }

  @Test
  void aPledgeIsCreatedUnderTheCodeItsManufacturerGetsInTheRun() {
    maker("Aegis Dynamics", "AEG", AEGIS);
    ObjectNode root = catalogue();
    P4kReducedRecords.manufacturer(root, AEGIS).put("code", "AEGS");
    pledge(root, CONCEPT_ID, CONCEPT_NAME, "AEGS");

    assertThat(assertPreviewAgrees(root)).anyMatch(row -> row.startsWith("SHIP_PLEDGE ADDED"));
  }

  @Test
  void aPledgeIsNotCreated_whenTheRunGivesItsCodeToASecondManufacturer() {
    maker(MAKER_NAME, MAKER_CODE, MAKER);
    maker("Parity Yards", "PYRD", SECOND_MAKER);
    ObjectNode root = catalogue();
    addMaker(root, SECOND_MAKER, "Parity Yards", MAKER_CODE);
    pledge(root, CONCEPT_ID, CONCEPT_NAME, MAKER_CODE);

    assertThat(assertPreviewAgrees(root))
        .anyMatch(
            row -> row.startsWith("SHIP_PLEDGE REVIEW") && row.contains("PLEDGE_NOT_CREATABLE"));
  }

  @Test
  void aPledgeFindsAShipByTheManufacturerNameTheRunLeads() {
    Manufacturer maker = maker("Alte Werft", "AWFT", MAKER);
    ship(MAKER_NAME.split(" ")[0] + " Findling", row -> row.setManufacturer(maker));
    ObjectNode root = catalogue();
    pledge(root, CONCEPT_ID, "Findling", MAKER_CODE);

    assertThat(assertPreviewAgrees(root))
        .anyMatch(row -> row.startsWith("SHIP_PLEDGE CHANGED") && row.contains("rsiPledgeListed"));
  }

  @Test
  void aPledgeFindsAShipByTheManufacturerTheRunLinksToIt() {
    maker(MAKER_NAME, MAKER_CODE, MAKER);
    ship(
        OTHER_NAME,
        row -> {
          row.setP4kUuid(OTHER);
          row.setClassName(OTHER_CLASS);
        });
    ObjectNode root = catalogue();
    pledge(root, CONCEPT_ID, "Other Ship", MAKER_CODE);

    assertThat(assertPreviewAgrees(root))
        .anyMatch(
            row -> row.startsWith("SHIP_PLEDGE REVIEW") && row.contains("PLEDGE_PLAYABLE_SHIP"));
  }

  @Test
  void aTwinIsFoundByTheManufacturerNameTheRunLeads() {
    Manufacturer maker = maker("Alte Werft", "AWFT", MAKER);
    ship(
        OTHER_NAME,
        row -> {
          row.setP4kUuid(OTHER);
          row.setClassName(OTHER_CLASS);
          row.setManufacturer(maker);
        });
    ship("Other Ship", _ -> {});

    assertThat(assertPreviewAgrees(catalogue())).anyMatch(row -> row.startsWith("SHIP MERGED"));
  }

  @Test
  void aPledgeNamedLikeAMergedTwin_findsOnlyTheRowThatStays() {
    Manufacturer maker = maker(MAKER_NAME, MAKER_CODE, MAKER);
    ship(
        OTHER_NAME,
        row -> {
          row.setP4kUuid(OTHER);
          row.setClassName(OTHER_CLASS);
          row.setManufacturer(maker);
        });
    ship("Other Ship", _ -> {});
    ObjectNode root = catalogue();
    pledge(root, TWIN_ID, "Other Ship", MAKER_CODE);

    assertThat(assertPreviewAgrees(root))
        .anyMatch(
            row -> row.startsWith("SHIP_PLEDGE REVIEW") && row.contains("PLEDGE_PLAYABLE_SHIP"));
  }

  @Test
  void aMergedTwinsMarkAndIdentity_leaveWithTheTwin() {
    Manufacturer maker = maker(MAKER_NAME, MAKER_CODE, MAKER);
    ship(
        OTHER_NAME,
        row -> {
          row.setP4kUuid(OTHER);
          row.setClassName(OTHER_CLASS);
          row.setManufacturer(maker);
        });
    ShipType twin = ship("Other Ship", _ -> {});
    list(twin);
    identity(twin, TWIN_ID, "other-ship");
    ObjectNode root = catalogue();
    pledge(root, TWIN_ID, "Anderer Name", MAKER_CODE);

    assertPreviewAgrees(root);
  }

  @Test
  void aMergedUexTwinOfAPledgedShip_keepsItListed() {
    ShipType concept =
        ship(
            CONCEPT_NAME,
            row -> {
              row.setRsiPledgeCreated(true);
              row.setSourceSystems(GameItemSourceSystem.P4K);
            });
    list(concept);
    identity(concept, CONCEPT_ID, "quellwolke");
    ship(
        "Quellwolke UEX",
        row -> {
          row.setSourceSystems(GameItemSourceSystem.UEX_ONLY);
          row.setUexVehicleId(UEX_ID);
          row.setUrlStore("https://robertsspaceindustries.com/pledge/ships/parity/Quellwolke");
        });
    for (int index = 0; index < 3; index++) {
      ShipType listed = ship("Parity Listed " + index, _ -> {});
      list(listed);
      identity(listed, UEX_ID + 1 + index, "parity-listed-" + index);
    }
    ObjectNode root = catalogue();
    for (int index = 0; index < 3; index++) {
      pledge(root, UEX_ID + 1 + index, "Parity Listed " + index, MAKER_CODE);
    }

    assertThat(assertPreviewAgrees(root)).anyMatch(row -> row.startsWith("SHIP MERGED"));
  }

  @Test
  void aShipFollowingItsSuccessor_isNotReportedVanished() {
    ship(
        BASE_NAME,
        row -> {
          row.setP4kUuid(DEPARTED);
          row.setClassName("TEST_Parity_Old");
        });

    assertThat(assertPreviewAgrees(catalogue()))
        .anyMatch(row -> row.startsWith("SHIP CHANGED " + BASE_CLASS + " p4k_uuid"))
        .noneMatch(row -> row.startsWith("SHIP VANISHED"));
  }

  @Test
  void aDepartedTwin_isMergedAndNotReportedVanished() {
    ship(
        OTHER_NAME,
        row -> {
          row.setP4kUuid(OTHER);
          row.setClassName(OTHER_CLASS);
        });
    ship(
        "Parity Departed Twin",
        row -> {
          row.setGameName(OTHER_NAME);
          row.setP4kUuid(DEPARTED_TWIN);
          row.setClassName("TEST_Parity_Departed");
        });

    assertThat(assertPreviewAgrees(catalogue()))
        .anyMatch(row -> row.startsWith("SHIP MERGED"))
        .noneMatch(row -> row.startsWith("SHIP VANISHED"));
  }

  @Test
  void anOverrideAgainstAMarkTheRunSets_isReported() {
    override(ship(CONCEPT_NAME, _ -> {}), ConceptOverride.FLIGHT_READY);
    ObjectNode root = catalogue();
    pledge(root, CONCEPT_ID, CONCEPT_NAME, MAKER_CODE);

    assertThat(assertPreviewAgrees(root))
        .anyMatch(row -> row.startsWith("SHIP CONCEPT_OVERRIDE_CONTRADICTED"));
  }

  @Test
  void anOverrideTheRunSettles_isNotReported() {
    override(ship(CONCEPT_NAME, _ -> {}), ConceptOverride.CONCEPT_SHIP);
    ObjectNode root = catalogue();
    pledge(root, CONCEPT_ID, CONCEPT_NAME, MAKER_CODE);

    assertThat(assertPreviewAgrees(root))
        .noneMatch(row -> row.startsWith("SHIP CONCEPT_OVERRIDE_CONTRADICTED"));
  }

  @Test
  void aMergedTwinsWikiUuid_countsAsTheSurvivors() {
    ship(
        OTHER_NAME,
        row -> {
          row.setP4kUuid(OTHER);
          row.setClassName(OTHER_CLASS);
        });
    ship(
        "Other Ship Wiki",
        row -> {
          row.setGameName(OTHER_NAME);
          row.setExternalUuid(DEPARTED);
        });

    assertThat(assertPreviewAgrees(catalogue()))
        .anyMatch(row -> row.startsWith("SHIP MERGED"))
        .anyMatch(row -> row.startsWith("SHIP IDENTITY_MISMATCH " + OTHER_CLASS));
  }

  @Test
  void rowsMovingToAnotherManufacturer_nameTheFormerOneAsTheRunLeavesIt() {
    maker(MAKER_NAME, MAKER_CODE, MAKER);
    Manufacturer former = maker("Alte Werft", "AWFT", SECOND_MAKER);
    ship(
        OTHER_NAME,
        row -> {
          row.setP4kUuid(OTHER);
          row.setClassName(OTHER_CLASS);
          row.setManufacturer(former);
        });
    item(P4kTestCatalogues.SHIELD, "Alter Schild", row -> row.setManufacturer(former));
    ObjectNode root = catalogue();
    addMaker(root, SECOND_MAKER, "Parity Yards", "PYRD");
    P4kReducedRecords.itemManufacturer(root, P4kTestCatalogues.SHIELD, MAKER);

    assertThat(assertPreviewAgrees(root))
        .filteredOn(row -> row.contains(" manufacturer_id "))
        .hasSize(2)
        .allMatch(row -> row.endsWith("Parity Yards -> " + MAKER_NAME));
  }

  @Test
  void aMaterialMovingToAnotherGroup_namesTheFormerOneAsTheRunLeavesIt() {
    MaterialCategory former = group("Altmetall", FORMER_GROUP);
    Material borase = new Material();
    borase.setName("Borase");
    borase.setType(MaterialType.RAW);
    borase.setCategory(former);
    materials.saveAndFlush(borase);
    ObjectNode root = catalogue();
    P4kCommodityFixtures.resourceGroup(root, FORMER_GROUP, "Metal", "Metal", null, null);
    P4kCommodityFixtures.resourceGroup(root, GROUP, "ParityGroup", "Parity Group", null, null);
    P4kReducedRecords.commodityPresentation(root, P4kCommodityFixtures.BORASE)
        .put("typeGuid", GROUP.toString());

    assertThat(assertPreviewAgrees(root))
        .anyMatch(
            row -> row.startsWith("COMMODITY CHANGED") && row.endsWith("Metal -> Parity Group"));
  }

  @Test
  void aBlueprintMovingToAnotherItem_namesTheFormerOneAsTheRunLeavesIt() {
    Blueprint blueprint = new Blueprint();
    blueprint.setScwikiKey("BP_CRAFT_vgl_armor_light_arms_01_01_20");
    blueprint.setP4kUuid(ARMS_BLUEPRINT);
    blueprint.setOutputItem(item(P4kTestCatalogues.SHIELD, "Alter Schild", _ -> {}));
    blueprints.saveAndFlush(blueprint);

    assertThat(assertPreviewAgrees(catalogue()))
        .filteredOn(row -> row.startsWith("BLUEPRINT CHANGED") && row.contains(" output_item"))
        .isNotEmpty()
        .noneMatch(row -> row.contains("Alter Schild"));
  }

  @Test
  void aShopMovingToAStarmapObjectTheRunCreates_namesTheObject() {
    ObjectNode before = catalogue();
    P4kReducedRecords.remove(
        before, P4kReducedRecords.STARMAP_OBJECTS, "guid", NEW_BABBAGE.toString());
    runs.apply(P4kTestCatalogues.bytes(before), true);

    assertThat(assertPreviewAgrees(catalogue()))
        .anyMatch(row ->
            row.startsWith("SHOP CHANGED")
                && row.contains("starmap_object_id")
                && row.endsWith("-> " + NEW_BABBAGE));
  }

  @Test
  void twoNewBlueprintsOfOneKey_areAConflict() {
    ObjectNode root = catalogue();
    P4kReducedRecords.copyBlueprint(root, ARMS_BLUEPRINT, NEW_BLUEPRINT, NEW_KEY);
    P4kReducedRecords.copyBlueprint(root, ARMS_BLUEPRINT, OTHER_BLUEPRINT, NEW_KEY);

    assertThat(assertPreviewAgrees(root))
        .filteredOn(row -> row.contains(NEW_KEY))
        .hasSize(2)
        .anyMatch(row -> row.startsWith("BLUEPRINT ADDED"))
        .anyMatch(row -> row.startsWith("BLUEPRINT REVIEW") && row.contains("GUID_CONFLICT"));
  }

  @Test
  void aNewBlueprintListedTwice_isAddedOnce() {
    ObjectNode root = catalogue();
    P4kReducedRecords.copyBlueprint(root, ARMS_BLUEPRINT, NEW_BLUEPRINT, NEW_KEY);
    P4kReducedRecords.copyBlueprint(root, NEW_BLUEPRINT, NEW_BLUEPRINT, NEW_KEY);

    assertThat(assertPreviewAgrees(root))
        .filteredOn(row -> row.contains(NEW_KEY))
        .singleElement(STRING)
        .startsWith("BLUEPRINT ADDED");
  }

  @Test
  void aNewCategoryListedTwice_isAddedOnce() {
    ObjectNode root = catalogue();
    P4kReducedRecords.rows(root, "definitions.blueprintCategories")
        .valueStream()
        .map(JsonNode::deepCopy)
        .toList()
        .forEach(P4kReducedRecords.rows(root, "definitions.blueprintCategories")::add);

    assertThat(assertPreviewAgrees(root))
        .filteredOn(row -> row.startsWith("BLUEPRINT_CATEGORY ADDED"))
        .isNotEmpty()
        .doesNotHaveDuplicates();
  }

  @Test
  void aNewGroupListedTwice_isAddedAndLinkedOnce() {
    ObjectNode root = catalogue();
    P4kCommodityFixtures.resourceGroup(root, FORMER_GROUP, "Metal", "Metal", null, null);
    P4kCommodityFixtures.resourceGroup(root, GROUP, "ParityGroup", "Parity", null, FORMER_GROUP);
    P4kReducedRecords.copy(
        root, P4kReducedRecords.RESOURCE_GROUPS, "guid", GROUP.toString(), GROUP.toString());
    P4kReducedRecords.commodityPresentation(root, P4kCommodityFixtures.BORASE)
        .put("typeGuid", GROUP.toString());

    assertThat(assertPreviewAgrees(root))
        .filteredOn(row -> row.startsWith("RESOURCE_GROUP") && row.contains("ParityGroup"))
        .hasSize(2)
        .anyMatch(row -> row.startsWith("RESOURCE_GROUP ADDED"))
        .anyMatch(row -> row.contains(" parent_id "));
  }

  @Test
  void twoNewGroupsOfOneClassName_areBothAdded() {
    ObjectNode root = catalogue();
    P4kCommodityFixtures.resourceGroup(root, FORMER_GROUP, "ParityGroup", "Parity", null, null);
    P4kCommodityFixtures.resourceGroup(root, GROUP, "ParityGroup", "Other", null, FORMER_GROUP);
    P4kReducedRecords.commodityPresentation(root, P4kCommodityFixtures.BORASE)
        .put("typeGuid", GROUP.toString());

    assertThat(assertPreviewAgrees(root))
        .filteredOn(row -> row.startsWith("RESOURCE_GROUP ADDED ParityGroup"))
        .hasSize(2);
  }

  @Test
  void twoGroupsNamingEachOtherAsParent_areLinkedOnce_underTheNamesOfTheRun() {
    group("Altmetall", FORMER_GROUP);
    group("Altgruppe", GROUP);
    ObjectNode root = catalogue();
    P4kCommodityFixtures.resourceGroup(root, FORMER_GROUP, "Metal", "Metal", null, GROUP);
    P4kCommodityFixtures.resourceGroup(root, GROUP, "ParityGroup", "Parity", null, FORMER_GROUP);

    assertThat(assertPreviewAgrees(root))
        .filteredOn(row -> row.contains(" parent_id "))
        .singleElement(STRING)
        .startsWith("RESOURCE_GROUP CHANGED Metal")
        .endsWith("-> Parity");
  }

  @Test
  void aRecipeNamesAMaterialAndAnItem_asTheRunLeavesThem() {
    ObjectNode root = catalogue();
    ObjectNode tier = P4kReducedRecords.blueprintTiers(root, ARMS_BLUEPRINT).getFirst();
    P4kReducedRecords.meaning(P4kReducedRecords.cost(tier, 0, 0))
        .removeAll()
        .put("type", "item")
        .put("itemGuid", P4kTestCatalogues.SHIELD.toString())
        .put("quantityUnits", 1)
        .put("minQuality", 0);
    runs.apply(P4kTestCatalogues.bytes(root), true);
    P4kReducedRecords.itemName(root, P4kTestCatalogues.SHIELD, "Parity Shield");
    P4kReducedRecords.translate(
        root,
        P4kReducedRecords.commodityPresentation(root, P4kTestCatalogues.ASLARITE),
        "name",
        "en",
        "Parity Aslarite");

    assertThat(assertPreviewAgrees(root))
        .filteredOn(row -> row.startsWith("BLUEPRINT CHANGED"))
        .anyMatch(row -> row.contains(" requirement_groups "))
        .anyMatch(row -> row.contains(" dismantle_returns "));
  }

  @Test
  void aMaterialOfAType_getsTheGroupUnderTheNameTheRunGivesIt() {
    group("Altgruppe", GROUP);
    material(
        "Parity Ore",
        row -> {
          row.setScwikiUuid(PARITY_TYPE);
          row.setCategory(adminCategory("Altmetall"));
        });
    ObjectNode root = catalogue();
    P4kCommodityFixtures.resourceGroup(root, GROUP, "ParityGroup", "Parity Group", null, null);
    P4kCommodityFixtures.resourceType(root, PARITY_TYPE, "ParityOre", "Parity Ore", GROUP);

    assertThat(assertPreviewAgrees(root))
        .anyMatch(row ->
            row.startsWith("COMMODITY CHANGED") && row.endsWith("Altmetall -> Parity Group"));
  }

  @Test
  void aMaterialOfAnAdminCategoryTheRunAdopts_isNotWithoutGroup() {
    MaterialCategory adopted = adminCategory("Parity Group");
    material(
        "Parity Ore",
        row -> {
          row.setScwikiUuid(PARITY_TYPE);
          row.setCategory(adopted);
        });
    ObjectNode root = catalogue();
    P4kCommodityFixtures.resourceGroup(root, GROUP, "ParityGroup", "Parity Group", null, null);
    P4kCommodityFixtures.resourceType(root, PARITY_TYPE, "ParityOre", "Parity Ore", null);

    assertThat(assertPreviewAgrees(root))
        .anyMatch(row -> row.startsWith("RESOURCE_GROUP CHANGED ParityGroup class_name"))
        .noneMatch(row -> row.contains("NO_RESOURCE_GROUP") && row.contains("Parity Ore"));
  }

  @Test
  void aCommodityIsFoundByTheWikiUuidAMergedTwinHandsOver() {
    twinOf("Parity Salvage", "Parity Salvage Twin");
    ObjectNode root = catalogue();
    P4kCommodityFixtures.commodity(
        root, PARITY_COMMODITY, "Parity_Scrap", "Parity Scrap", PARITY_TYPE, null);

    assertThat(assertPreviewAgrees(root))
        .anyMatch(row -> row.startsWith("COMMODITY MERGED"))
        .anyMatch(row -> row.startsWith("COMMODITY CHANGED Parity_Scrap name"))
        .noneMatch(row -> row.startsWith("COMMODITY ADDED Parity_Scrap"));
  }

  @Test
  void aMaterialIsKnownByTheWikiUuidAMergedTwinHandsOver() {
    twinOf("Parity Salvage", "Parity Salvage Twin");
    ObjectNode root = catalogue();
    P4kCommodityFixtures.resourceGroup(root, GROUP, "ParityGroup", "Parity Group", null, null);
    P4kCommodityFixtures.resourceType(root, PARITY_TYPE, "ParityScrap", "Parity Scrap", GROUP);

    assertThat(assertPreviewAgrees(root))
        .anyMatch(row -> row.startsWith("COMMODITY MERGED"))
        .anyMatch(row -> row.startsWith("COMMODITY CHANGED") && row.endsWith("-> Parity Group"))
        .noneMatch(row -> row.contains("p4k_hidden_at") && row.contains("Parity Salvage"));
  }

  @Test
  void aMaterialThatReturnsWithoutAGroup_isUpForReview() {
    material(
        "Parity Scrap",
        row -> {
          row.setP4kUuid(PARITY_COMMODITY);
          row.setP4kDeletedAt(Instant.EPOCH);
        });
    ObjectNode root = catalogue();
    P4kCommodityFixtures.commodity(
        root, PARITY_COMMODITY, "Parity_Scrap", "Parity Scrap", PARITY_TYPE, GROUP);

    assertThat(assertPreviewAgrees(root))
        .anyMatch(row -> row.startsWith("COMMODITY REAPPEARED Parity_Scrap"))
        .anyMatch(row -> row.contains("NO_RESOURCE_GROUP") && row.contains("Parity Scrap"));
  }

  @Test
  void aRowTakesTheNameAnotherOneGivesUpInTheRun() {
    ship(OTHER_NAME, row -> row.setP4kUuid(BASE));
    ship("Parity Former Ship", row -> row.setP4kUuid(OTHER));

    assertThat(assertPreviewAgrees(catalogue()))
        .anyMatch(row -> row.contains(" name ") && row.endsWith(OTHER_NAME + " -> " + BASE_NAME))
        .anyMatch(row -> row.endsWith("Parity Former Ship -> " + OTHER_NAME));
  }

  @Test
  void aBlueprintMovingToAnotherCategory_namesBothAsTheRunLeavesThem() {
    ObjectNode root = catalogue();
    runs.apply(P4kTestCatalogues.bytes(root), true);
    for (JsonNode category : P4kReducedRecords.rows(root, "definitions.blueprintCategories")) {
      ((ObjectNode) category)
          .put("className", "Parity" + P4kReducedRecords.text(category, "className"));
    }
    P4kReducedRecords.blueprintPresentation(root, ARMS_BLUEPRINT)
        .put("category", OTHER_CATEGORY.toString());

    assertThat(assertPreviewAgrees(root))
        .anyMatch(row ->
            row.startsWith("BLUEPRINT CHANGED")
                && row.endsWith("ParityFPSArmours -> ParityVehicleComponentS4"));
  }

  @ParameterizedTest
  @EnumSource(mode = EnumSource.Mode.EXCLUDE, names = "SHIP_PLEDGE")
  void aStoredRecordListedTwice_isChangedOnce_toWhatTheFirstStates(P4kKind kind) {
    ObjectNode root = catalogue();
    runs.apply(P4kTestCatalogues.bytes(root), true);
    P4kRepeatedRecords.repeat(root, kind);

    assertThat(assertPreviewAgrees(root))
        .doesNotHaveDuplicates()
        .noneMatch(row -> row.contains(P4kRepeatedRecords.SECOND))
        .anyMatch(row ->
            row.startsWith(kind + " UNKNOWN_VALUE " + kind.getCatalogueField() + " guid")
                && row.endsWith("-> repeated"))
        .filteredOn(row -> row.startsWith(kind + " CHANGED"))
        .allMatch(row -> row.contains(P4kRepeatedRecords.FIRST))
        .matches(rows -> rows.isEmpty() == KEEPS_CLASS_NAME.contains(kind));
  }

  @NotNull
  private List<String> assertPreviewAgrees(@NotNull ObjectNode root) {
    return new P4kPreviewParity(runs, changes, entityManager).assertAgrees(root);
  }

  @NotNull
  private Manufacturer maker(@NotNull String name, @NotNull String code, @NotNull UUID guid) {
    Manufacturer maker = new Manufacturer();
    maker.setName(name);
    maker.setAbbreviation(code);
    maker.setP4kUuid(guid);
    return manufacturers.saveAndFlush(maker);
  }

  @NotNull
  private ShipType ship(@NotNull String name, @NotNull Consumer<ShipType> setup) {
    ShipType ship = new ShipType();
    ship.setName(name);
    ship.setSourceSystems(GameItemSourceSystem.WIKI_ONLY);
    setup.accept(ship);
    return ships.saveAndFlush(ship);
  }

  @NotNull
  private GameItem item(
      @NotNull UUID guid, @NotNull String name, @NotNull Consumer<GameItem> setup) {
    GameItem item = new GameItem();
    item.setName(name);
    item.setP4kUuid(guid);
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    setup.accept(item);
    return items.saveAndFlush(item);
  }

  @NotNull
  private MaterialCategory group(@NotNull String name, @NotNull UUID guid) {
    MaterialCategory group = new MaterialCategory();
    group.setName(name);
    group.setP4kUuid(guid);
    return categories.saveAndFlush(group);
  }

  /**
   * Stores a category no game record names.
   *
   * @param name its name
   * @return the saved row
   */
  @NotNull
  private MaterialCategory adminCategory(@NotNull String name) {
    MaterialCategory category = new MaterialCategory();
    category.setName(name);
    return categories.saveAndFlush(category);
  }

  @NotNull
  private Material material(@NotNull String name, @NotNull Consumer<Material> setup) {
    Material material = new Material();
    material.setName(name);
    material.setType(MaterialType.NO_REFINE);
    material.setSourceSystems(MaterialSourceSystem.UEX_ONLY);
    setup.accept(material);
    return materials.saveAndFlush(material);
  }

  /**
   * Stores a UEX material and the invisible SC Wiki twin of {@link #PARITY_TYPE} an alias names.
   *
   * @param name the material's name
   * @param twin the twin's name
   */
  private void twinOf(@NotNull String name, @NotNull String twin) {
    MaterialExternalAlias alias = new MaterialExternalAlias();
    alias.setSourceSystem(MaterialExternalAliasSource.REFINERY_SCREEN);
    alias.setExternalName(twin);
    alias.setMaterial(material(name, _ -> {}));
    alias.setCreatedBy("system");
    aliases.saveAndFlush(alias);
    material(
        twin,
        row -> {
          row.setSourceSystems(MaterialSourceSystem.WIKI_ONLY);
          row.setIsVisible(false);
          row.setScwikiUuid(PARITY_TYPE);
        });
  }

  private void override(@NotNull ShipType ship, @NotNull ConceptOverride override) {
    ships.changeConceptOverrideIfVersionMatches(ship.getId(), override, 0L);
  }

  /**
   * Marks a ship type as listed by the pledge dataset.
   *
   * @param ship the ship type
   */
  private void list(@NotNull ShipType ship) {
    ships.changeRsiPledge(List.of(ship.getId()), true, RsiProductionStatus.IN_CONCEPT);
  }

  private void identity(@NotNull ShipType ship, int rsiId, @NotNull String slug) {
    ShipTypeRsiIdentity identity = new ShipTypeRsiIdentity();
    identity.setRsiId(rsiId);
    identity.setShipTypeId(ship.getId());
    identity.setSlug(slug);
    identity.setStoreName(ship.getName());
    identity.setSource(RsiIdentitySource.PLEDGE_DATASET);
    identities.saveAndFlush(identity);
  }

  /**
   * Builds the fixture with a player base, a same-name edition of it, another player ship of a
   * manufacturer of its own and an empty pledge dataset.
   *
   * @return the catalogue tree
   */
  @NotNull
  private static ObjectNode catalogue() {
    ObjectNode root =
        P4kTestCatalogues.withEdition(BASE, BASE_CLASS, EDITION, EDITION_CLASS, BASE_NAME);
    addMaker(root, MAKER, MAKER_NAME, MAKER_CODE);
    ObjectNode other = P4kReducedRecords.copyShip(root, BASE, OTHER, OTHER_CLASS);
    P4kReducedRecords.name(root, other, "name", OTHER_NAME, null);
    P4kReducedRecords.shipManufacturer(root, OTHER, MAKER);
    pledges(root).removeAll();
    return root;
  }

  private static void addMaker(
      @NotNull ObjectNode root, @NotNull UUID guid, @NotNull String name, @NotNull String code) {
    P4kReducedRecords.copyManufacturer(root, AEGIS, guid, "TEST_" + name.replace(' ', '_'), code);
    P4kReducedRecords.name(
        root, P4kReducedRecords.manufacturerLocalization(root, guid), "name", name, null);
  }

  private static void pledge(
      @NotNull ObjectNode root, int rsiId, @NotNull String storeName, @Nullable String code) {
    pledges(root)
        .addObject()
        .put("rsiId", rsiId)
        .put("slug", storeName.replace(' ', '-'))
        .put("storeName", storeName)
        .put("manufacturerCode", code)
        .put("productionStatus", "in-concept");
  }

  @NotNull
  private static ArrayNode pledges(@NotNull ObjectNode root) {
    return (ArrayNode) P4kReducedRecords.catalog(root).get("shipStorePledges").get("rows");
  }
}
