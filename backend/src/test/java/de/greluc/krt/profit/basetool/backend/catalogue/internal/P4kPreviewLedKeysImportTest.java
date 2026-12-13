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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * A preview reports the rows its APPLY writes when a record of the run gives a stored row another
 * name: the later records' class-name and name steps and a blueprint's output name read the name
 * the run led, as the APPLY does (REQ-P4K-007, REQ-P4K-021).
 */
@SpringBootTest
@Transactional
class P4kPreviewLedKeysImportTest {

  /** A copy of the fixture's shield: same name, type, sub-type and size. */
  private static final UUID SHIELD_COPY = UUID.fromString("0f000000-0000-4000-8000-00000005c1e1");

  private static final String SHIELD_COPY_CLASS = P4kTestCatalogues.SHIELD_CLASS + "_tow";

  /** The base ship the test makes of the fixture's player ship. */
  private static final UUID BASE = UUID.fromString("0f000000-0000-4000-8000-0000000b5e11");

  /** A same-name player edition of {@link #BASE}, made of the fixture's AI ship. */
  private static final UUID EDITION = UUID.fromString("0f000000-0000-4000-8000-0000000b5e12");

  private static final String BASE_CLASS = "TEST_PreviewLedKeys_Base";
  private static final String EDITION_CLASS = "TEST_PreviewLedKeys_Edition";
  private static final String SHIP_NAME = "Preview Led Keys Ship";

  /** The fixture's Aegis Dynamics, stored up front, so the APPLY creates no brand. */
  private static final UUID AEGS = UUID.fromString("cf4a74bf-eb2c-462a-9b78-f7f2724c31d2");

  /** A player ship carrying the in-game name of a retired seeded ship. */
  private static final UUID RELEASED_COPY = UUID.fromString("0f000000-0000-4000-8000-0000000b5e13");

  private static final String RELEASED_CLASS = "TEST_PreviewLedKeys_Released";
  private static final String RELEASED_COPY_CLASS = "TEST_PreviewLedKeys_ReleasedCopy";
  private static final String RELEASED_NAME = "Preview Led Keys Released Ship";

  /** A brand whose stored row the run renames. */
  private static final UUID LED_BRAND = UUID.fromString("0f000000-0000-4000-8000-0000000ba401");

  /** A brand named as the stored row of {@link #LED_BRAND} was. */
  private static final UUID OLD_BRAND = UUID.fromString("0f000000-0000-4000-8000-0000000ba402");

  private static final String OLD_BRAND_NAME = "Preview Led Keys Old Brand";

  /** The fixture's Origin Jumpworks, the template of an added brand. */
  private static final UUID ORIGIN = UUID.fromString("1e47a9ec-a3f0-431d-be0e-377712e1ed84");

  /** The name Borase and Aslarite share; a blueprint of the fixture references Aslarite. */
  private static final String COMMODITY_NAME = "Preview Led Keys Commodity";

  /** The fixture's light-armour blueprint, whose class name is its SC Wiki key. */
  private static final String ARMS_KEY = "BP_CRAFT_vgl_armor_light_arms_01_01_20";

  /** The class name of the item {@link #ARMS_KEY} produces. */
  private static final String ARMS_ITEM_CLASS = "vgl_armor_light_arms_01_01_20";

  /** The English name of the item {@link #ARMS_KEY} produces. */
  private static final String ARMS_ITEM_NAME = "TrueDef-Pro Arms Silver/Gold/Grey";

  @Autowired private P4kImportService imports;
  @Autowired private P4kImportJobRepository jobs;
  @Autowired private P4kImportChangeRepository changes;
  @Autowired private GameItemRepository items;
  @Autowired private ShipTypeRepository ships;
  @Autowired private ManufacturerRepository manufacturers;
  @Autowired private MaterialRepository materials;
  @Autowired private BlueprintRepository blueprints;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(imports, jobs);
  }

  @Test
  void aPreviewCoversACopyByTheNameItsItemTakes_asTheApplyDoes() {
    ObjectNode root = P4kTestCatalogues.tree();
    GameItem row = new GameItem();
    row.setName("Preview Led Keys Old Shield Name");
    row.setClassName(P4kTestCatalogues.SHIELD_CLASS);
    items.saveAndFlush(row);
    P4kReducedRecords.copyItem(root, P4kTestCatalogues.SHIELD, SHIELD_COPY, SHIELD_COPY_CLASS);

    assertPreviewAgrees(
        P4kTestCatalogues.bytes(root), P4kKind.ITEM, "COVERED " + SHIELD_COPY_CLASS);
  }

  @Test
  void aPreviewCoversAnEditionByTheNameItsBaseTakes_asTheApplyDoes() {
    storeAegis();
    ShipType row = new ShipType();
    row.setName("Preview Led Keys Old Ship Name");
    row.setClassName(BASE_CLASS);
    row.setSourceSystems(GameItemSourceSystem.BOTH);
    ships.saveAndFlush(row);
    ObjectNode root =
        P4kTestCatalogues.withEdition(BASE, BASE_CLASS, EDITION, EDITION_CLASS, SHIP_NAME);
    moveToEnd(root, EDITION);

    assertPreviewAgrees(P4kTestCatalogues.bytes(root), P4kKind.SHIP, "COVERED " + EDITION_CLASS);
  }

  @Test
  void aPreviewSeesTheNameARetiredSeededShipGivesUp_asTheApplyDoes() {
    ShipType row = new ShipType();
    row.setName(RELEASED_NAME);
    row.setClassName(RELEASED_CLASS);
    row.setSourceSystems(GameItemSourceSystem.P4K);
    row.setP4kUuid(P4kTestCatalogues.AI_SHIP);
    ships.saveAndFlush(row);
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode retired = P4kReducedRecords.ship(root, P4kTestCatalogues.AI_SHIP);
    retired.put("className", RELEASED_CLASS);
    P4kReducedRecords.translate(root, retired, "name", "en", RELEASED_NAME);
    ObjectNode copy =
        P4kReducedRecords.copyShip(
            root, P4kTestCatalogues.PLAYER_SHIP, RELEASED_COPY, RELEASED_COPY_CLASS);
    P4kReducedRecords.translate(root, copy, "name", "en", RELEASED_NAME);

    assertPreviewAgrees(
        P4kTestCatalogues.bytes(root), P4kKind.SHIP, "UNMATCHED " + RELEASED_COPY_CLASS);
  }

  @Test
  void aPreviewLeavesTheOldNameOfARenamedManufacturerFree_asTheApplyDoes() {
    Manufacturer row = new Manufacturer();
    row.setName(OLD_BRAND_NAME);
    row.setAbbreviation("PLKL");
    row.setP4kUuid(LED_BRAND);
    manufacturers.saveAndFlush(row);
    ObjectNode root = P4kTestCatalogues.tree();
    brand(root, LED_BRAND, "PLKL", "Preview Led Keys Led Brand");
    brand(root, OLD_BRAND, "PLKO", OLD_BRAND_NAME);

    assertPreviewAgrees(P4kTestCatalogues.bytes(root), P4kKind.MANUFACTURER, "UNMATCHED PLKO");
  }

  @Test
  void aPreviewCreatesNoCommodityUnderTheNameARenamedMaterialTakes_asTheApplyDoes() {
    Material row = new Material();
    row.setName("Preview Led Keys Old Commodity");
    row.setType(MaterialType.NO_REFINE);
    row.setSourceSystems(MaterialSourceSystem.BOTH);
    row.setP4kUuid(P4kCommodityFixtures.BORASE);
    materials.saveAndFlush(row);
    ObjectNode root = P4kTestCatalogues.tree();
    rename(root, P4kCommodityFixtures.BORASE, COMMODITY_NAME);
    rename(root, P4kTestCatalogues.ASLARITE, COMMODITY_NAME);

    assertPreviewAgrees(P4kTestCatalogues.bytes(root), P4kKind.COMMODITY, "UNMATCHED Aslarite");
  }

  @Test
  void aPreviewReadsTheOutputNameOffTheNameTheProducedItemTakes_asTheApplyDoes() {
    GameItem item = new GameItem();
    item.setName("Preview Led Keys Old Arms Name");
    item.setClassName(ARMS_ITEM_CLASS);
    items.saveAndFlush(item);
    Blueprint blueprint = new Blueprint();
    blueprint.setScwikiUuid(UUID.randomUUID());
    blueprint.setScwikiKey(ARMS_KEY);
    blueprint.setOutputName(ARMS_ITEM_NAME);
    blueprints.saveAndFlush(blueprint);

    assertPreviewAgrees(
        P4kTestCatalogues.bytes(P4kTestCatalogues.tree()),
        P4kKind.BLUEPRINT,
        "CHANGED " + ARMS_KEY + " output_item_id");
  }

  /** Stores the fixture's Aegis Dynamics under its P4K GUID. */
  private void storeAegis() {
    Manufacturer aegis = new Manufacturer();
    aegis.setName("Aegis Dynamics");
    aegis.setAbbreviation("AEG");
    aegis.setP4kUuid(AEGS);
    manufacturers.saveAndFlush(aegis);
  }

  /**
   * Previews a catalogue, then applies it with "create new items and ships", which a preview
   * counts, and asserts both report the same rows of a kind.
   *
   * @param catalogue the catalogue
   * @param kind the kind compared
   * @param expected a row the preview must report
   */
  private void assertPreviewAgrees(byte[] catalogue, P4kKind kind, String expected) {
    List<String> previewed = P4kImportRuns.lines(runs.previewWithReport(catalogue).changes(), kind);
    List<String> applied =
        P4kImportRuns.lines(
            P4kImportRuns.report(changes, runs.apply(catalogue, true).runId()), kind);

    assertThat(previewed).contains(expected);
    assertThat(applied).containsExactlyInAnyOrderElementsOf(previewed);
  }

  /**
   * Appends a brand of its own, made of the fixture's Origin Jumpworks.
   *
   * @param root the catalogue tree
   * @param guid the brand's GUID
   * @param code the brand's class name and code
   * @param name the brand's English name
   */
  private static void brand(ObjectNode root, UUID guid, String code, String name) {
    P4kReducedRecords.copyManufacturer(root, ORIGIN, guid, code, code);
    P4kReducedRecords.manufacturerLocalization(root, guid)
        .put("name", P4kReducedRecords.text(root, "@manufacturer_Name" + code, name, null));
  }

  /**
   * Gives a commodity another English name and keeps its key and German name.
   *
   * @param root the catalogue tree
   * @param guid the commodity's GUID
   * @param name the English name
   */
  private static void rename(ObjectNode root, UUID guid, String name) {
    P4kReducedRecords.translate(
        root, P4kReducedRecords.commodityPresentation(root, guid), "name", "en", name);
  }

  /**
   * Moves the row of a ship to the end of the ship list, so every other ship is matched first.
   *
   * @param root the catalogue tree
   * @param guid the ship's GUID
   */
  private static void moveToEnd(ObjectNode root, UUID guid) {
    ObjectNode ship = P4kReducedRecords.ship(root, guid);
    P4kReducedRecords.remove(root, P4kReducedRecords.SHIPS, "guid", guid.toString());
    P4kReducedRecords.rows(root, P4kReducedRecords.SHIPS).add(ship);
  }
}
