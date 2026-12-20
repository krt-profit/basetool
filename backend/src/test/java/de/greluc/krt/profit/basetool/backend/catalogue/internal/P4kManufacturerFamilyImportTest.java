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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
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
 * A brand's sibling records resolve to the brand's row, a record borrowing another brand's name
 * keeps its own, and an APPLY settles the manufacturer cases it no longer raises (REQ-P4K-016,
 * REQ-P4K-058).
 */
@SpringBootTest
@Transactional
class P4kManufacturerFamilyImportTest {

  /** The fixture's Aegis Dynamics record. */
  private static final UUID AEGS = UUID.fromString("cf4a74bf-eb2c-462a-9b78-f7f2724c31d2");

  /** A sibling of Aegis the test adds: same name key, no code. */
  private static final UUID AEGS_ENV = UUID.fromString("0f000000-0000-4000-8000-00000000ae01");

  /** A record the test adds that borrows Aegis's name key under a code of its own. */
  private static final UUID FSKI = UUID.fromString("0f000000-0000-4000-8000-00000000f5c1");

  /** The fixture's Aegis cooler, a player item. */
  private static final UUID BRACER = UUID.fromString("4ec3037b-4b6f-4837-b00d-cd9b4836a82a");

  @Autowired private P4kImportService imports;
  @Autowired private P4kImportJobRepository jobs;
  @Autowired private P4kReviewCaseRepository cases;
  @Autowired private P4kImportChangeRepository changes;
  @Autowired private ManufacturerRepository manufacturers;
  @Autowired private GameItemRepository items;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(imports, jobs);
  }

  @Test
  void aSiblingIsCoveredByTheBrandRow_andAnItemOfItResolvesToTheBrand() {
    Manufacturer aegis = manufacturers.saveAndFlush(manufacturer("Aegis Dynamics", AEGS));
    ObjectNode root = withSibling();
    P4kReducedRecords.itemManufacturer(root, BRACER, AEGS_ENV);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), true).runId();

    assertThat(openCase(AEGS_ENV)).isFalse();
    assertThat(reports(runId, P4kChangeType.COVERED, AEGS_ENV)).isTrue();
    assertThat(items.findByP4kUuid(BRACER))
        .hasValueSatisfying(bracer -> assertThat(bracer.getManufacturer()).isEqualTo(aegis));
  }

  @Test
  void aSeededItemNamingASibling_getsTheBrandALaterShipSeeds() {
    UUID runId = runs.apply(withSeededSiblingItem(), true).runId();

    Manufacturer aegis = manufacturers.findByP4kUuid(AEGS).orElseThrow();
    assertThat(items.findByP4kUuid(BRACER))
        .hasValueSatisfying(bracer -> assertThat(bracer.getManufacturer()).isEqualTo(aegis));
    assertThat(reports(runId, P4kChangeType.COVERED, AEGS_ENV)).isTrue();
    assertThat(reports(runId, P4kChangeType.UNMATCHED, AEGS_ENV)).isFalse();
  }

  @Test
  void aSecondApplyOfAnUnchangedCatalogue_writesNothing() {
    byte[] catalogue = withSeededSiblingItem();
    runs.apply(catalogue, true);

    UUID second = runs.apply(catalogue, true).runId();

    assertThat(writes(second)).isEmpty();
  }

  @Test
  void aSiblingListedBeforeItsPrimary_isCoveredByTheStoredBrandRowThePrimaryTakes() {
    Manufacturer aegis = manufacturers.saveAndFlush(manufacturer("Aegis Dynamics", null));
    ObjectNode root = withSibling();
    listLastManufacturerFirst(root);
    byte[] catalogue = P4kTestCatalogues.bytes(root);

    UUID first = runs.apply(catalogue, false).runId();

    assertThat(aegis.getP4kUuid()).isEqualTo(AEGS);
    assertThat(openCase(AEGS)).isFalse();
    assertThat(reports(first, P4kChangeType.COVERED, AEGS_ENV)).isTrue();
    assertThat(writes(runs.apply(catalogue, false).runId())).isEmpty();
  }

  @Test
  void aPreviewCoversASiblingByTheStoredBrandRowItsPrimaryMatched_asTheApplyDoes() {
    manufacturers.saveAndFlush(manufacturer("Aegis Dynamics", null));
    byte[] catalogue = P4kTestCatalogues.bytes(withSibling());

    List<String> previewed =
        P4kImportRuns.lines(runs.previewWithReport(catalogue).changes(), P4kKind.MANUFACTURER);
    List<String> applied =
        P4kImportRuns.lines(
            P4kImportRuns.report(changes, runs.apply(catalogue, true).runId()),
            P4kKind.MANUFACTURER);

    assertThat(previewed).contains("COVERED AEGS_ENV");
    assertThat(applied).containsExactlyInAnyOrderElementsOf(previewed);
  }

  @Test
  void aSeededItemNamingASibling_getsTheBrandAnEarlierItemSeeded() {
    ObjectNode root = withSibling();
    P4kReducedRecords.itemManufacturer(root, P4kTestCatalogues.SHIELD, AEGS);
    P4kReducedRecords.itemManufacturer(root, BRACER, AEGS_ENV);

    runs.apply(P4kTestCatalogues.bytes(root), true);

    Manufacturer aegis = manufacturers.findByP4kUuid(AEGS).orElseThrow();
    assertThat(items.findByP4kUuid(BRACER))
        .hasValueSatisfying(bracer -> assertThat(bracer.getManufacturer()).isEqualTo(aegis));
  }

  @Test
  void aSiblingOfABrandNoSeededRowNames_isReportedUnmatchedOnce() {
    UUID runId = runs.apply(P4kTestCatalogues.bytes(withSibling()), false).runId();

    assertThat(manufacturers.findByP4kUuid(AEGS)).isEmpty();
    assertThat(P4kImportRuns.report(changes, runId))
        .filteredOn(change -> AEGS_ENV.equals(change.getGuid()))
        .extracting(P4kImportChange::getChangeType)
        .containsExactly(P4kChangeType.UNMATCHED);
  }

  @Test
  void aRowHoldingASiblingMovesToTheFreePrimary() {
    Manufacturer aegis = manufacturers.saveAndFlush(manufacturer("Aegis Dynamics", AEGS_ENV));

    runs.apply(P4kTestCatalogues.bytes(withSibling()), false);

    assertThat(aegis.getP4kUuid()).isEqualTo(AEGS);
    assertThat(aegis.getAbbreviation()).isEqualTo("AEG");
    assertThat(openCase(AEGS)).isFalse();
    assertThat(openCase(AEGS_ENV)).isFalse();
  }

  @Test
  void aRecordBorrowingABrandsNameKeepsItsOwnName_andOpensNoNameConflict() {
    manufacturers.saveAndFlush(manufacturer("Aegis Dynamics", AEGS));
    Manufacturer fishkill = manufacturers.saveAndFlush(manufacturer("Fishkill", FSKI));

    runs.apply(P4kTestCatalogues.bytes(withBorrower()), false);

    assertThat(fishkill.getName()).isEqualTo("Fishkill");
    assertThat(fishkill.getAbbreviation()).isEqualTo("FSKI");
    assertThat(
            cases.findByKindAndGuidAndReason(
                P4kKind.MANUFACTURER, FSKI, P4kReviewReason.NAME_CONFLICT))
        .isEmpty();
  }

  @Test
  void aBorrowerRowLosesTheLendersTexts_andAttestsOnlyItsCode() {
    Manufacturer aegis = manufacturers.saveAndFlush(manufacturer("Aegis Dynamics", AEGS));
    Manufacturer fishkill = manufacturers.saveAndFlush(manufacturer("Fishkill", FSKI));
    byte[] catalogue = P4kTestCatalogues.bytes(withBorrower());
    runs.apply(catalogue, false);
    assertThat(aegis.getNameDe()).isNotNull();
    assertThat(aegis.getDescription()).isNotNull();
    assertThat(aegis.getDescriptionDe()).isNotNull();
    fishkill.setNameDe(aegis.getNameDe());
    fishkill.setDescription(aegis.getDescription());
    fishkill.setDescriptionDe(aegis.getDescriptionDe());
    fishkill.setP4kValueOrigins(aegis.getP4kValueOrigins());
    manufacturers.saveAndFlush(fishkill);

    UUID second = runs.apply(catalogue, false).runId();

    assertThat(fishkill.getNameDe()).isNull();
    assertThat(fishkill.getDescription()).isNull();
    assertThat(fishkill.getDescriptionDe()).isNull();
    assertThat(fishkill.getP4kValueOrigins().columns()).containsOnlyKeys("abbreviation");
    assertThat(P4kImportRuns.lines(P4kImportRuns.report(changes, second), P4kKind.MANUFACTURER))
        .contains(
            "CHANGED FSKI name_de", "CHANGED FSKI description", "CHANGED FSKI description_de");
  }

  @Test
  void aBorrowerRowKeepsATextThatDiffersFromTheLenders_unattested() {
    manufacturers.saveAndFlush(manufacturer("Aegis Dynamics", AEGS));
    Manufacturer fishkill = manufacturer("Fishkill", FSKI);
    fishkill.setDescription("Kinetic weapons made by Fishkill.");
    manufacturers.saveAndFlush(fishkill);

    runs.apply(P4kTestCatalogues.bytes(withBorrower()), false);

    assertThat(fishkill.getDescription()).isEqualTo("Kinetic weapons made by Fishkill.");
    assertThat(fishkill.getP4kValueOrigins().originOf("description", fishkill.getDescription()))
        .isNull();
  }

  @Test
  void aBorrowerTheMovingRowGivesUpLandsOnItsWikiRow_whicheverRowLoadsFirst() {
    Manufacturer fishkill = manufacturer("Fishkill", null);
    fishkill.setScwikiUuid(FSKI);
    manufacturers.saveAndFlush(fishkill);
    Manufacturer aegis = manufacturers.saveAndFlush(manufacturer("Aegis Dynamics", FSKI));

    runs.apply(P4kTestCatalogues.bytes(withBorrower()), false);
    manufacturers.flush();

    assertThat(aegis.getP4kUuid()).isEqualTo(AEGS);
    assertThat(fishkill.getP4kUuid()).isEqualTo(FSKI);
    assertThat(openCase(AEGS)).isFalse();
    assertThat(openCase(FSKI)).isFalse();
  }

  @Test
  void anApplyClosesTheManufacturerCasesItNoLongerRaises() {
    UUID firstRun = runs.apply(P4kTestCatalogues.fixtureBytes(), false).runId();
    P4kReviewCase stale = new P4kReviewCase();
    stale.setKind(P4kKind.MANUFACTURER);
    stale.setGuid(AEGS);
    stale.setReason(P4kReviewReason.NAME_CONFLICT);
    stale.setFirstRunId(firstRun);
    stale.setLastRunId(firstRun);
    cases.saveAndFlush(stale);

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(stale.getStatus()).isEqualTo(P4kReviewStatus.REVIEWED);
    assertThat(stale.getResolution()).isEqualTo(P4kReviewResolution.RESOLVED);
  }

  private List<String> writes(UUID runId) {
    return P4kImportRuns.report(changes, runId).stream()
        .filter(change -> change.getChangeType().writesRow())
        .map(change ->
            change.getKind()
                + " "
                + change.getChangeType()
                + " "
                + change.getClassName()
                + " "
                + change.getFieldName())
        .toList();
  }

  private boolean reports(UUID runId, P4kChangeType type, UUID guid) {
    return P4kImportRuns.report(changes, runId).stream()
        .anyMatch(change ->
            change.getChangeType() == type
                && change.getKind() == P4kKind.MANUFACTURER
                && guid.equals(change.getGuid()));
  }

  private boolean openCase(UUID guid) {
    return cases
        .findByKindAndGuidAndReason(P4kKind.MANUFACTURER, guid, P4kReviewReason.GUID_CONFLICT)
        .filter(review -> review.getStatus() == P4kReviewStatus.OPEN)
        .isPresent();
  }

  /**
   * Builds the fixture with a sibling of Aegis Dynamics: the same name key, no code.
   *
   * @return the catalogue tree
   */
  private static ObjectNode withSibling() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.copyManufacturer(root, AEGS, AEGS_ENV, "AEGS_ENV", "");
    return root;
  }

  /**
   * Builds the fixture with a sibling of Aegis Dynamics that the player item {@link #BRACER} names;
   * on a database without Aegis, the item is seeded before the Aegis ship that seeds the brand.
   *
   * @return the catalogue bytes
   */
  private static byte[] withSeededSiblingItem() {
    ObjectNode root = withSibling();
    P4kReducedRecords.itemManufacturer(root, BRACER, AEGS_ENV);
    return P4kTestCatalogues.bytes(root);
  }

  /**
   * Builds the fixture with {@link #FSKI}, a record borrowing the name key of Aegis Dynamics under
   * a code of its own, listed before every other manufacturer.
   *
   * @return the catalogue tree
   */
  private static ObjectNode withBorrower() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.copyManufacturer(root, AEGS, FSKI, "FSKI", "FSKI");
    listLastManufacturerFirst(root);
    return root;
  }

  /**
   * Moves the last manufacturer record to the front of the manufacturers.
   *
   * @param root the catalogue tree
   */
  private static void listLastManufacturerFirst(ObjectNode root) {
    ArrayNode records = P4kReducedRecords.rows(root, P4kReducedRecords.MANUFACTURERS);
    records.insert(0, records.remove(records.size() - 1));
  }

  private static Manufacturer manufacturer(String name, UUID p4kUuid) {
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setName(name);
    manufacturer.setAbbreviation(name);
    manufacturer.setP4kUuid(p4kUuid);
    return manufacturer;
  }
}
