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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCompression;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The corrections overlay of the P4K import (REQ-P4K-091, REQ-P4K-092, REQ-P4K-094): every kind but
 * the pledge dataset is correctable, a live correction replaces its value on every APPLY before any
 * reconciler, a curator's wins over an scmdb one, a run opens the three correction cases on their
 * conditions and settles them, and a preview writes nothing.
 */
@SpringBootTest
@Transactional
class P4kCorrectionImportTest {

  /** Gorgon Defender Industries, code {@code GODI} in the fixture. */
  private static final UUID GORGON = UUID.fromString("57bfcf3d-13f6-4c2c-b7c7-6bf8eacb8a24");

  /** The manufacturer code the fixture lists for Gorgon, as stored JSON. */
  private static final String RAW_CODE = "\"GODI\"";

  /** The Guild Steward standing, minimum reputation 480,000 in the fixture. */
  private static final UUID GUILD_STEWARD = UUID.fromString("177eb8d1-729a-4867-a164-a083153b30af");

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private ManufacturerRepository manufacturerRepository;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private ShopRepository shopRepository;
  @Autowired private ShopItemRepository shopItemRepository;
  @Autowired private ShipTypeP4kVariantRepository variantRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private ReputationStandingRepository standingRepository;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;
  private Manufacturer gorgon;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
    Manufacturer row = new Manufacturer();
    row.setName("Gorgon Old Name");
    row.setAbbreviation("GOR");
    row.setP4kUuid(GORGON);
    gorgon = manufacturerRepository.save(row);
  }

  /**
   * Stores a live correction.
   *
   * @param kind the kind
   * @param guid the record GUID
   * @param path the field path
   * @param index the list index, or {@code null}
   * @param value the corrected value as JSON
   * @param source who made it
   * @return the stored correction
   */
  private @NotNull P4kCorrection correction(
      @NotNull P4kKind kind,
      @NotNull UUID guid,
      @NotNull String path,
      @Nullable Integer index,
      @NotNull String value,
      @NotNull P4kCorrectionSource source) {
    P4kCorrection correction = P4kTestCorrections.curators(kind, guid, path, index, value);
    if (source != P4kCorrectionSource.CURATOR) {
      correction.setSource(source);
      correction.setCreatedBy(null);
      correction.setReasonDe(null);
      correction.setReasonEn("scmdb note");
    }
    return correctionRepository.saveAndFlush(correction);
  }

  /**
   * Corrects Gorgon's code.
   *
   * @param value the corrected code as JSON
   * @return the stored correction
   */
  private @NotNull P4kCorrection gorgonCode(@NotNull String value) {
    return correction(
        P4kKind.MANUFACTURER, GORGON, "code", null, value, P4kCorrectionSource.CURATOR);
  }

  /**
   * Applies the fixture catalogue.
   *
   * @return the run's id
   */
  private @NotNull UUID apply() {
    return apply(P4kTestCatalogues.tree());
  }

  /**
   * Applies a catalogue tree.
   *
   * @param root the tree
   * @return the run's id
   */
  private @NotNull UUID apply(@NotNull ObjectNode root) {
    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();
    entityManager.flush();
    entityManager.clear();
    return Objects.requireNonNull(runId);
  }

  /**
   * Reads the cases about one correction.
   *
   * @param correction the correction
   * @return its cases
   */
  private @NotNull List<P4kReviewCase> casesOf(@NotNull P4kCorrection correction) {
    return caseRepository.findByReasonIn(P4kReviewReason.CORRECTION_REASONS).stream()
        .filter(reviewCase -> correction.getId().equals(reviewCase.getCorrectionId()))
        .toList();
  }

  /**
   * Reads one stored correction afresh.
   *
   * @param correction the correction
   * @return its stored state
   */
  private @NotNull P4kCorrection reload(@NotNull P4kCorrection correction) {
    return correctionRepository.findById(correction.getId()).orElseThrow();
  }

  /**
   * Reads Gorgon's stored code.
   *
   * @return the abbreviation
   */
  private @Nullable String gorgonCode() {
    return manufacturerRepository.findById(gorgon.getId()).orElseThrow().getAbbreviation();
  }

  @Test
  void aCuratorsCorrection_replacesTheValueOnEveryApply_andTheRunReportsIt() {
    P4kCorrection correction = gorgonCode("\"GDX\"");

    UUID first = apply();

    assertThat(gorgonCode()).isEqualTo("GDX");
    P4kCorrection stored = reload(correction);
    assertThat(stored.getRawValue()).isEqualTo(RAW_CODE);
    assertThat(stored.getLastSeenRawValue()).isEqualTo(RAW_CODE);
    assertThat(stored.getLastAppliedRunId()).isEqualTo(first);
    assertThat(changeRepository.findAll())
        .filteredOn(change -> first.equals(change.getRunId()))
        .filteredOn(change -> change.getChangeType() == P4kChangeType.CORRECTED)
        .singleElement()
        .satisfies(change -> {
          assertThat(change.getKind()).isEqualTo(P4kKind.MANUFACTURER);
          assertThat(change.getFieldName()).isEqualTo("code");
          assertThat(change.getOldValue()).isEqualTo(RAW_CODE);
          assertThat(change.getNewValue()).isEqualTo("\"GDX\"");
        });
    assertThat(casesOf(correction)).isEmpty();

    UUID second = apply();

    assertThat(gorgonCode()).isEqualTo("GDX");
    assertThat(reload(correction).getLastAppliedRunId()).isEqualTo(second);
  }

  @Test
  void aCuratorsCorrection_winsOverAnScmdbOneOnTheSameAddress() {
    P4kCorrection scmdb =
        correction(
            P4kKind.MANUFACTURER, GORGON, "code", null, "\"SCM\"", P4kCorrectionSource.SCMDB);
    P4kCorrection curator = gorgonCode("\"CUR\"");

    apply();

    assertThat(gorgonCode()).isEqualTo("CUR");
    assertThat(reload(curator).getLastSeenRawValue()).isEqualTo(RAW_CODE);
    assertThat(reload(scmdb).getLastSeenRawValue()).isNull();
    assertThat(reload(scmdb).getLastAppliedRunId()).isNull();
  }

  @Test
  void aValueTheExportNowCarries_opensSourceFixed_whichTheRunSettles() {
    P4kCorrection correction = gorgonCode(RAW_CODE);

    apply();

    assertThat(gorgonCode()).isEqualTo("GODI");
    assertThat(reload(correction).getLastAppliedRunId()).isNull();
    assertThat(casesOf(correction))
        .singleElement()
        .satisfies(reviewCase -> {
          assertThat(reviewCase.getReason()).isEqualTo(P4kReviewReason.CORRECTION_SOURCE_FIXED);
          assertThat(reviewCase.getKind()).isEqualTo(P4kKind.MANUFACTURER);
          assertThat(reviewCase.getStatus()).isEqualTo(P4kReviewStatus.OPEN);
        });

    P4kCorrection changed = reload(correction);
    changed.setCorrectedValue("\"GDX\"");
    correctionRepository.saveAndFlush(changed);
    apply();

    assertThat(gorgonCode()).isEqualTo("GDX");
    assertThat(casesOf(correction))
        .singleElement()
        .satisfies(reviewCase -> {
          assertThat(reviewCase.getStatus()).isEqualTo(P4kReviewStatus.REVIEWED);
          assertThat(reviewCase.getResolution()).isEqualTo(P4kReviewResolution.RESOLVED);
        });

    P4kCorrection back = reload(correction);
    back.setCorrectedValue(RAW_CODE);
    correctionRepository.saveAndFlush(back);
    apply();

    assertThat(casesOf(correction))
        .singleElement()
        .satisfies(
            reviewCase -> assertThat(reviewCase.getStatus()).isEqualTo(P4kReviewStatus.OPEN));
  }

  @Test
  void aRawValueThatChangedSinceTheCorrection_opensRawChanged_andTheCorrectionStillApplies() {
    P4kCorrection correction = gorgonCode("\"GDX\"");
    correction.setRawValue("\"GDI\"");
    correctionRepository.saveAndFlush(correction);

    apply();

    assertThat(gorgonCode()).isEqualTo("GDX");
    assertThat(reload(correction).getRawValue()).isEqualTo("\"GDI\"");
    assertThat(reload(correction).getLastSeenRawValue()).isEqualTo(RAW_CODE);
    assertThat(casesOf(correction))
        .singleElement()
        .satisfies(reviewCase ->
            assertThat(reviewCase.getReason()).isEqualTo(P4kReviewReason.CORRECTION_RAW_CHANGED));
  }

  @Test
  void aPathTheRecordNoLongerReaches_opensTargetMissing_andChangesNothing() {
    P4kCorrection correction =
        correction(
            P4kKind.MANUFACTURER,
            GORGON,
            "retiredField",
            null,
            "\"GDX\"",
            P4kCorrectionSource.CURATOR);

    apply();

    assertThat(gorgonCode()).isEqualTo("GODI");
    assertThat(reload(correction).getLastSeenRawValue()).isNull();
    assertThat(casesOf(correction))
        .singleElement()
        .satisfies(reviewCase ->
            assertThat(reviewCase.getReason())
                .isEqualTo(P4kReviewReason.CORRECTION_TARGET_MISSING));
  }

  @Test
  void aCorrectionWhoseRecordTheExportDoesNotList_rests() {
    P4kCorrection correction =
        correction(
            P4kKind.MANUFACTURER,
            UUID.fromString("0b7c8d1e-2f30-4a51-8c62-7d8e9fa0b1c2"),
            "code",
            null,
            "\"GDX\"",
            P4kCorrectionSource.CURATOR);

    apply();

    assertThat(reload(correction).getLastSeenRawValue()).isNull();
    assertThat(reload(correction).getLastAppliedRunId()).isNull();
    assertThat(casesOf(correction)).isEmpty();
  }

  @Test
  void aLiftedCorrection_appliesNoMore_andItsOpenCaseClosesAsResolved() {
    P4kCorrection correction = gorgonCode(RAW_CODE);
    apply();
    assertThat(casesOf(correction))
        .singleElement()
        .extracting(P4kReviewCase::getStatus)
        .isEqualTo(P4kReviewStatus.OPEN);

    P4kCorrection lifted = reload(correction);
    lifted.setLiftedAt(Instant.now());
    lifted.setLiftedBy(P4kTestCorrections.CURATOR);
    correctionRepository.saveAndFlush(lifted);
    apply();

    assertThat(gorgonCode()).isEqualTo("GODI");
    assertThat(casesOf(correction))
        .singleElement()
        .extracting(P4kReviewCase::getResolution)
        .isEqualTo(P4kReviewResolution.RESOLVED);
  }

  @Test
  void aListEntry_isReplaced_orRemoved() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "Krt AllStop");
    GameItem armour = item(P4kShopFixtures.HEAVY_ARMOUR, "Krt Heavy Arms");
    ObjectNode root = P4kTestCatalogues.tree();
    UUID dumpers = P4kShopFixtures.guid(root, P4kShopFixtures.DUMPERS_DEPOT);
    int shieldAt = indexOf(P4kShopFixtures.itemGuids(root, P4kShopFixtures.DUMPERS_DEPOT), shield);
    P4kCorrection replace =
        correction(
            P4kKind.SHOP,
            dumpers,
            "itemGuids",
            shieldAt,
            "\"" + P4kShopFixtures.HEAVY_ARMOUR + "\"",
            P4kCorrectionSource.CURATOR);

    apply(root);

    assertThat(itemsOf(dumpers)).contains(armour.getId()).doesNotContain(shield.getId());

    P4kCorrection removal = reload(replace);
    removal.setCorrectedValue("null");
    correctionRepository.saveAndFlush(removal);
    runs.apply(P4kTestCatalogues.bytes(root), false, true);
    entityManager.flush();
    entityManager.clear();

    assertThat(itemsOf(dumpers)).doesNotContain(shield.getId(), armour.getId());
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void anItemACorrectionTakesOffAShopsList_goesWithoutTheOverride(boolean replaced) {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "Krt AllStop");
    item(P4kShopFixtures.HEAVY_ARMOUR, "Krt Heavy Arms");
    ObjectNode root = P4kTestCatalogues.tree();
    UUID dumpers = P4kShopFixtures.guid(root, P4kShopFixtures.DUMPERS_DEPOT);
    apply(root);
    assertThat(itemsOf(dumpers)).contains(shield.getId());
    correction(
        P4kKind.SHOP,
        dumpers,
        "itemGuids",
        indexOf(P4kShopFixtures.itemGuids(root, P4kShopFixtures.DUMPERS_DEPOT), shield),
        replaced ? "\"" + P4kShopFixtures.HEAVY_ARMOUR + "\"" : "null",
        P4kCorrectionSource.CURATOR);

    apply(root);

    assertThat(itemsOf(dumpers)).doesNotContain(shield.getId());
  }

  @Test
  void aCorrectedEntryOfAShopsList_opensTargetMissing_whileAnotherEntryCannotBeRead() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "Krt AllStop");
    GameItem armour = item(P4kShopFixtures.HEAVY_ARMOUR, "Krt Heavy Arms");
    ObjectNode root = P4kTestCatalogues.tree();
    UUID dumpers = P4kShopFixtures.guid(root, P4kShopFixtures.DUMPERS_DEPOT);
    apply(root);
    ArrayNode guids = P4kShopFixtures.itemGuids(root, P4kShopFixtures.DUMPERS_DEPOT);
    int shieldAt = indexOf(guids, shield);
    guids.set(shieldAt, P4kCells.withState("unreadable"));
    guids.add(P4kCells.withState("unreadable"));
    P4kCorrection correction =
        correction(
            P4kKind.SHOP,
            dumpers,
            "itemGuids",
            shieldAt,
            "\"" + P4kShopFixtures.HEAVY_ARMOUR + "\"",
            P4kCorrectionSource.CURATOR);

    apply(root);

    assertThat(itemsOf(dumpers)).contains(shield.getId()).doesNotContain(armour.getId());
    assertThat(casesOf(correction))
        .extracting(P4kReviewCase::getReason)
        .containsExactly(P4kReviewReason.CORRECTION_TARGET_MISSING);
  }

  @Test
  void aShipACorrectionStatesIsNoVariant_losesItsRowWithoutTheOverride() {
    apply();
    assertThat(variantRepository.existsById(P4kTestCatalogues.AI_SHIP)).isTrue();
    correction(
        P4kKind.SHIP,
        P4kTestCatalogues.AI_SHIP,
        "variantOf",
        null,
        "null",
        P4kCorrectionSource.CURATOR);

    apply();

    assertThat(variantRepository.existsById(P4kTestCatalogues.AI_SHIP)).isFalse();
  }

  @Test
  void aNullAtAListEntrysPlace_opensTargetMissing_andTheRunGoesOn() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "Krt AllStop");
    ObjectNode root = P4kTestCatalogues.tree();
    UUID dumpers = P4kShopFixtures.guid(root, P4kShopFixtures.DUMPERS_DEPOT);
    int shieldAt = indexOf(P4kShopFixtures.itemGuids(root, P4kShopFixtures.DUMPERS_DEPOT), shield);
    P4kCorrection correction =
        correction(
            P4kKind.SHOP,
            dumpers,
            "itemGuids[" + shieldAt + "]",
            null,
            "null",
            P4kCorrectionSource.CURATOR);

    apply(root);

    assertThat(itemsOf(dumpers)).contains(shield.getId());
    assertThat(casesOf(correction))
        .singleElement()
        .extracting(P4kReviewCase::getReason)
        .isEqualTo(P4kReviewReason.CORRECTION_TARGET_MISSING);
  }

  @Test
  void anEntryTheExportCannotRead_takesTheValueOfItsCorrection() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "Krt AllStop");
    GameItem armour = item(P4kShopFixtures.HEAVY_ARMOUR, "Krt Heavy Arms");
    ObjectNode root = P4kTestCatalogues.tree();
    UUID dumpers = P4kShopFixtures.guid(root, P4kShopFixtures.DUMPERS_DEPOT);
    ArrayNode guids = P4kShopFixtures.itemGuids(root, P4kShopFixtures.DUMPERS_DEPOT);
    int shieldAt = indexOf(guids, shield);
    guids.set(shieldAt, P4kCells.withState("unreadable"));
    correction(
        P4kKind.SHOP,
        dumpers,
        "itemGuids",
        shieldAt,
        "\"" + P4kShopFixtures.HEAVY_ARMOUR + "\"",
        P4kCorrectionSource.CURATOR);

    apply(root);

    assertThat(itemsOf(dumpers)).contains(armour.getId());
  }

  @Test
  void aPreview_appliesTheCorrections_butWritesNothing() {
    P4kCorrection correction = gorgonCode("\"GDX\"");

    P4kImportService.P4kPreview preview =
        service.previewImport(P4kCompression.toStoredPayload(P4kTestCatalogues.fixtureBytes()));

    assertThat(preview.changes())
        .filteredOn(change -> change.getChangeType() == P4kChangeType.CORRECTED)
        .singleElement()
        .extracting(P4kImportChange::getNewValue)
        .isEqualTo("\"GDX\"");
    entityManager.flush();
    entityManager.clear();
    assertThat(gorgonCode()).isEqualTo("GOR");
    assertThat(reload(correction).getLastSeenRawValue()).isNull();
    assertThat(reload(correction).getRawValue()).isNull();
  }

  @ParameterizedTest
  @EnumSource(value = P4kKind.class, names = "SHIP_PLEDGE", mode = EnumSource.Mode.EXCLUDE)
  void everyKindButThePledgeDataset_canBeStoredAsACorrection(P4kKind kind) {
    P4kCorrection correction =
        correction(kind, UUID.randomUUID(), "name", null, "\"x\"", P4kCorrectionSource.CURATOR);

    assertThat(reload(correction).getKind()).isEqualTo(kind);
  }

  @Test
  void aCorrectionOfAReputationStanding_replacesItsValueOnEveryApply() {
    correction(
        P4kKind.REPUTATION_STANDING,
        GUILD_STEWARD,
        "minReputation",
        null,
        "500000",
        P4kCorrectionSource.CURATOR);

    apply();

    assertThat(
            standingRepository.findAll().stream()
                .filter(standing -> GUILD_STEWARD.equals(standing.getP4kUuid()))
                .findFirst()
                .orElseThrow()
                .getMinReputation())
        .isEqualTo(500_000L);
  }

  /**
   * Stores a game item the shops can list.
   *
   * @param guid the item's GUID
   * @param name its name
   * @return the stored item
   */
  private @NotNull GameItem item(@NotNull UUID guid, @NotNull String name) {
    GameItem item = new GameItem();
    item.setName(name);
    item.setP4kUuid(guid);
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    return gameItemRepository.save(item);
  }

  /**
   * Finds the position of an item in a shop's item list.
   *
   * @param guids the list
   * @param item the item
   * @return its position
   */
  private static int indexOf(@NotNull ArrayNode guids, @NotNull GameItem item) {
    String guid = String.valueOf(item.getP4kUuid());
    for (int i = 0; i < guids.size(); i++) {
      JsonNode entry = P4kReducedRecords.value(guids.get(i));
      if (entry != null && guid.equals(entry.asString())) {
        return i;
      }
    }
    throw new AssertionError("The shop does not list " + guid);
  }

  /**
   * Reads the items a shop lists.
   *
   * @param shopGuid the shop's GUID
   * @return the item ids
   */
  private @NotNull List<UUID> itemsOf(@NotNull UUID shopGuid) {
    UUID shopId =
        shopRepository.findAll().stream()
            .filter(shop -> shopGuid.equals(shop.getP4kUuid()))
            .findFirst()
            .orElseThrow()
            .getId();
    return shopItemRepository.findAll().stream()
        .filter(link -> shopId.equals(link.getShopId()))
        .map(ShopItem::getGameItemId)
        .toList();
  }
}
