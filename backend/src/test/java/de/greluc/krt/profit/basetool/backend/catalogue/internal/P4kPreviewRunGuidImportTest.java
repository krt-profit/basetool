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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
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
 * A preview reports the rows its APPLY writes when a record depends on what an earlier record of
 * the same run did: it sees a stored row without a P4K GUID under the GUID the run gave it, and it
 * resolves the manufacturer an earlier seed creates, as the APPLY does (REQ-P4K-007, REQ-P4K-021,
 * REQ-P4K-050, REQ-P4K-054).
 */
@SpringBootTest
@Transactional
class P4kPreviewRunGuidImportTest {

  /** The base ship the test makes of the fixture's player ship. */
  private static final UUID BASE = UUID.fromString("0f000000-0000-4000-8000-0000000b5e01");

  /** A same-name player edition of {@link #BASE}, made of the fixture's AI ship. */
  private static final UUID EDITION = UUID.fromString("0f000000-0000-4000-8000-0000000b5e02");

  private static final String BASE_CLASS = "TEST_PreviewRunGuid_Base";
  private static final String EDITION_CLASS = "TEST_PreviewRunGuid_Edition";
  private static final String SHIP_NAME = "Preview Run Guid Ship";

  /** The fixture's Aegis Dynamics, which {@link #BASE} and {@link #AEGIS_COOLER} name. */
  private static final UUID AEGS = UUID.fromString("cf4a74bf-eb2c-462a-9b78-f7f2724c31d2");

  /** The English name the test gives the fixture's shield before copying it. */
  private static final String SHIELD_NAME = "Preview Run Guid Shield";

  private static final String AEGS_CLASS = "AEGS";
  private static final String AEGS_NAME = "Aegis Dynamics";

  /** The fixture's Anvil Aerospace, which no record these runs seed names, so none creates it. */
  private static final UUID ANVL = UUID.fromString("b922abdb-0634-4358-9eee-60118f3cf3a7");

  /** A ship name led by the Aegis brand (REQ-P4K-059). */
  private static final String AEGIS_SHIP_NAME = "Aegis Preview Seeded Brand";

  /**
   * The fixture's Aegis cooler, a player item no row holds; it is reconciled before the ships, so
   * its seed creates Aegis Dynamics when no row holds the brand.
   */
  private static final UUID AEGIS_COOLER = UUID.fromString("4ec3037b-4b6f-4837-b00d-cd9b4836a82a");

  /** A second Aegis cooler the test adds after {@link #AEGIS_COOLER}, under its own name. */
  private static final UUID COOLER_PROBE = UUID.fromString("0f000000-0000-4000-8000-0000000c0de1");

  private static final String COOLER_PROBE_CLASS = "TEST_PreviewSeededBrand_Cooler";
  private static final String COOLER_PROBE_NAME = "Preview Seeded Brand Cooler";

  private static final String MANUFACTURER_COLUMN = "manufacturer_id";

  /** A copy of the fixture's shield the test adds: same name, type, sub-type and size. */
  private static final UUID SHIELD_COPY = UUID.fromString("0f000000-0000-4000-8000-00000005c1d1");

  private static final String SHIELD_COPY_CLASS = P4kTestCatalogues.SHIELD_CLASS + "_tow";

  @Autowired private P4kImportService imports;
  @Autowired private P4kImportJobRepository jobs;
  @Autowired private P4kImportChangeRepository changes;
  @Autowired private ShipTypeRepository ships;
  @Autowired private GameItemRepository items;
  @Autowired private ManufacturerRepository manufacturers;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(imports, jobs);
  }

  @Test
  void aPreviewCoversAnEditionByTheRowItsBaseMatched_asTheApplyDoes() {
    Manufacturer aegis = new Manufacturer();
    aegis.setName(AEGS_NAME);
    aegis.setAbbreviation("AEG");
    aegis.setP4kUuid(AEGS);
    manufacturers.saveAndFlush(aegis);
    ShipType row = new ShipType();
    row.setName(SHIP_NAME);
    row.setClassName(BASE_CLASS);
    row.setSourceSystems(GameItemSourceSystem.BOTH);
    ships.saveAndFlush(row);
    ObjectNode root =
        P4kTestCatalogues.withEdition(BASE, BASE_CLASS, EDITION, EDITION_CLASS, SHIP_NAME);
    moveToEnd(root, EDITION);

    assertPreviewAgrees(P4kTestCatalogues.bytes(root), P4kKind.SHIP, "COVERED " + EDITION_CLASS);
  }

  @Test
  void aPreviewCoversACopyByTheRowItsItemMatched_asTheApplyDoes() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.itemName(root, P4kTestCatalogues.SHIELD, SHIELD_NAME);
    GameItem row = new GameItem();
    row.setName(SHIELD_NAME);
    row.setClassName(P4kTestCatalogues.SHIELD_CLASS);
    items.saveAndFlush(row);
    P4kReducedRecords.copyItem(root, P4kTestCatalogues.SHIELD, SHIELD_COPY, SHIELD_COPY_CLASS);

    assertPreviewAgrees(
        P4kTestCatalogues.bytes(root), P4kKind.ITEM, "COVERED " + SHIELD_COPY_CLASS);
  }

  @Test
  void aPreviewLeadsTheBrandAnItemSeedCreatesOntoAMatchedShip_asTheApplyDoes() {
    ShipType row = new ShipType();
    row.setName(SHIP_NAME);
    row.setClassName(BASE_CLASS);
    row.setSourceSystems(GameItemSourceSystem.BOTH);
    ships.saveAndFlush(row);
    byte[] catalogue =
        P4kTestCatalogues.bytes(
            P4kTestCatalogues.withEdition(BASE, BASE_CLASS, EDITION, EDITION_CLASS, SHIP_NAME));

    assertSeedResolves(catalogue, P4kKind.SHIP, BASE_CLASS);
  }

  @Test
  void aPreviewLeadsTheBrandAShipNameBeginsWith_whenAnItemSeedCreatesIt_asTheApplyDoes() {
    ShipType row = new ShipType();
    row.setName(AEGIS_SHIP_NAME);
    row.setClassName(BASE_CLASS);
    row.setSourceSystems(GameItemSourceSystem.BOTH);
    ships.saveAndFlush(row);
    ObjectNode root =
        P4kTestCatalogues.withEdition(BASE, BASE_CLASS, EDITION, EDITION_CLASS, AEGIS_SHIP_NAME);
    P4kReducedRecords.shipManufacturer(root, BASE, ANVL);

    assertSeedResolves(P4kTestCatalogues.bytes(root), P4kKind.SHIP, BASE_CLASS);
  }

  @Test
  void aPreviewLeadsTheBrandAnEarlierSeedCreatesOntoAMatchedItem_asTheApplyDoes() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.copyItem(root, AEGIS_COOLER, COOLER_PROBE, COOLER_PROBE_CLASS);
    P4kReducedRecords.itemName(root, COOLER_PROBE, COOLER_PROBE_NAME);
    GameItem row = new GameItem();
    row.setName(COOLER_PROBE_NAME);
    row.setClassName(COOLER_PROBE_CLASS);
    items.saveAndFlush(row);

    assertSeedResolves(P4kTestCatalogues.bytes(root), P4kKind.ITEM, COOLER_PROBE_CLASS);
  }

  /**
   * Asserts that a run seeds Aegis Dynamics and that its preview, like its APPLY, leads the new
   * brand onto a matched row of a later record.
   *
   * @param catalogue the catalogue
   * @param kind the matched row's kind
   * @param className the matched record's class name
   */
  private void assertSeedResolves(byte[] catalogue, P4kKind kind, String className) {
    List<P4kImportChange> previewed =
        assertPreviewAgrees(catalogue, kind, "CHANGED " + className + " " + MANUFACTURER_COLUMN);

    assertThat(P4kImportRuns.lines(previewed, P4kKind.MANUFACTURER))
        .contains("ADDED " + AEGS_CLASS);
    assertThat(previewed)
        .filteredOn(change -> className.equals(change.getClassName()))
        .filteredOn(change -> MANUFACTURER_COLUMN.equals(change.getFieldName()))
        .extracting(P4kImportChange::getNewValue)
        .containsExactly(AEGS_NAME);
  }

  /**
   * Previews a catalogue, then applies it with "create new items and ships", which a preview
   * counts, and asserts both report the same rows of a kind and of the manufacturers.
   *
   * @param catalogue the catalogue
   * @param kind the kind compared besides the manufacturers
   * @param expected a row of the kind the preview must report
   * @return the preview's report rows
   */
  private List<P4kImportChange> assertPreviewAgrees(
      byte[] catalogue, P4kKind kind, String expected) {
    List<P4kImportChange> previewed = runs.previewWithReport(catalogue).changes();
    List<P4kImportChange> applied =
        P4kImportRuns.report(changes, runs.apply(catalogue, true).runId());

    assertThat(P4kImportRuns.lines(previewed, kind)).contains(expected);
    for (P4kKind compared : List.of(kind, P4kKind.MANUFACTURER)) {
      assertThat(P4kImportRuns.lines(applied, compared))
          .as("%s rows", compared)
          .containsExactlyInAnyOrderElementsOf(P4kImportRuns.lines(previewed, compared));
    }
    return previewed;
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
