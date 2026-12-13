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
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A preview reports the rows its APPLY writes when a record finds a stored row without a P4K GUID
 * that an earlier record of the same run matched: the preview sees that row under the GUID the run
 * gave it, as the APPLY does (REQ-P4K-007, REQ-P4K-050, REQ-P4K-054).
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

  /**
   * The fixture's Aegis Dynamics, which {@link #BASE} names; stored up front, so the APPLY does not
   * create the brand a preview cannot resolve.
   */
  private static final UUID AEGS = UUID.fromString("cf4a74bf-eb2c-462a-9b78-f7f2724c31d2");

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
    aegis.setName("Aegis Dynamics");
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
    moveToEnd(root, "ships", EDITION);

    assertPreviewAgrees(P4kTestCatalogues.bytes(root), P4kKind.SHIP, "COVERED " + EDITION_CLASS);
  }

  @Test
  void aPreviewCoversACopyByTheRowItsItemMatched_asTheApplyDoes() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode shield = P4kTestCatalogues.record(root, "items", P4kTestCatalogues.SHIELD);
    GameItem row = new GameItem();
    row.setName(shield.get("name").get("en").asString());
    row.setClassName(P4kTestCatalogues.SHIELD_CLASS);
    items.saveAndFlush(row);
    ObjectNode copy = shield.deepCopy();
    copy.put("guid", SHIELD_COPY.toString());
    copy.put("className", SHIELD_COPY_CLASS);
    ((ArrayNode) root.get("items")).add(copy);

    assertPreviewAgrees(
        P4kTestCatalogues.bytes(root), P4kKind.ITEM, "COVERED " + SHIELD_COPY_CLASS);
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
   * Moves the record of a GUID to the end of its kind, so every other record is matched first.
   *
   * @param root the catalogue tree
   * @param kind the kind's field
   * @param guid the record's GUID
   */
  private static void moveToEnd(ObjectNode root, String kind, UUID guid) {
    ArrayNode records = (ArrayNode) root.get(kind);
    for (int i = 0; i < records.size(); i++) {
      if (guid.toString().equals(records.get(i).get("guid").asString())) {
        records.add(records.remove(i));
        return;
      }
    }
    throw new IllegalArgumentException("No " + kind + " record " + guid);
  }
}
