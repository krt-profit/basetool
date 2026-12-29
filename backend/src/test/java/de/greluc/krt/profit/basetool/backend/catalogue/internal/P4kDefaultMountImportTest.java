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
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDefaultMounts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogItemRows;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogVariant;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemDto;
import jakarta.persistence.EntityManagerFactory;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The P4K import stores the reduced catalogue's default mounts per item and vehicle while the
 * counts cover every vehicle loadout, replaces them on the next APPLY and moves them on an item
 * merge (REQ-P4K-084, ADR-0370 Amendment 3).
 */
@SpringBootTest
@Transactional
class P4kDefaultMountImportTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** A {@code player} laser cannon of the reduced fixture with uneditable mounts only. */
  private static final UUID LASER = UUID.fromString("00ab31a0-7de2-44f7-a567-7ff88fdbad49");

  /** A {@code player} salvage head of the reduced fixture with editable and uneditable mounts. */
  private static final UUID SALVAGE_HEAD = UUID.fromString("f8aabcb1-83b9-4b08-8846-acc77082cd4d");

  /** A vehicle GUID. */
  private static final UUID HORNET = UUID.fromString("e379e38c-459a-4705-be7d-49a5f5d7a928");

  /** A second vehicle GUID. */
  private static final UUID RELIANT = UUID.fromString("28f22bb8-9f1c-4a46-9a39-20bcb1e5000e");

  /** A third vehicle GUID. */
  private static final UUID IDRIS = UUID.fromString("db599a7a-7d25-4045-b770-c0c0ab3538e6");

  /** A vehicle no fixture names. */
  private static final UUID UNKNOWN_VEHICLE =
      UUID.fromString("6a1f0c52-3b7e-4f0d-9a34-2f5f6d1c8e01");

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private GameItemDefaultMountRepository mountRepository;
  @Autowired private ExchangeCatalogItemRows exchange;
  @Autowired private CatalogueItemReassignmentRepository reassignments;
  @Autowired private EntityManagerFactory entityManagerFactory;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesTheMountsPerVehicle_summingARepeatedGuidAndSkippingUnflaggedMounts() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    mounts(
        root,
        LASER,
        "{'byVehicle':["
            + vehicle(HORNET, "'editable':2,'uneditable':0")
            + ","
            + vehicle(HORNET, "'editable':1,'uneditable':1")
            + ","
            + vehicle(RELIANT, "'editable':0,'uneditable':3")
            + ","
            + vehicle(IDRIS, "'editable':0,'uneditable':0,'presentUnmarked':4,'absentFlags':1")
            + "]}");

    runs.apply(P4kTestCatalogues.bytes(root), true);

    assertThat(stored(LASER))
        .containsOnly(entry(HORNET, List.of(3, 1)), entry(RELIANT, List.of(0, 3)));
    assertThat(stored(SALVAGE_HEAD)).isNotEmpty();
    assertThat(stored(SALVAGE_HEAD).values().stream().mapToInt(counts -> counts.get(0)).sum())
        .isEqualTo(21);
    assertThat(stored(SALVAGE_HEAD).values().stream().mapToInt(counts -> counts.get(1)).sum())
        .isEqualTo(5);
  }

  @Test
  void aSecondApply_replacesAnItemsMounts_andAnItemThatStatesNoneLosesThem() {
    runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true);
    assertThat(stored(LASER)).isNotEmpty();
    assertThat(stored(SALVAGE_HEAD)).isNotEmpty();
    ObjectNode root = P4kTestCatalogues.reducedTree();
    mounts(root, LASER, "{'byVehicle':[" + vehicle(RELIANT, "'editable':1,'uneditable':0") + "]}");
    row(root, SALVAGE_HEAD)
        .set(
            P4kDefaultMounts.FIELD,
            json("{'state':'absent','value':null,'containsEncryptedSource':false}"));

    runs.apply(P4kTestCatalogues.bytes(root), true, true);

    assertThat(stored(LASER)).containsOnly(entry(RELIANT, List.of(1, 0)));
    assertThat(stored(SALVAGE_HEAD)).isEmpty();
  }

  @Test
  void mountsPastTheMassGuard_stay_withoutAttestation_besideTheChangedOnes() {
    runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true);
    Map<UUID, List<Integer>> expected = new HashMap<>(stored(LASER));
    expected.put(RELIANT, List.of(7, 0));
    ObjectNode root = P4kTestCatalogues.reducedTree();
    mounts(root, LASER, "{'byVehicle':[" + vehicle(RELIANT, "'editable':7,'uneditable':0") + "]}");
    byte[] catalogue = P4kTestCatalogues.bytes(root);

    List<String> preview = skipped(runs.previewWithReport(catalogue).changes());
    UUID runId = runs.apply(catalogue, true).runId();

    assertThat(stored(LASER)).isEqualTo(expected);
    UUID laser = gameItemRepository.findByP4kUuid(LASER).orElseThrow().getId();
    assertThat(mountRepository.findAllMounts())
        .filteredOn(row -> laser.equals(row.getGameItemId()))
        .filteredOn(row -> !RELIANT.equals(row.getVehicleGuid()))
        .isNotEmpty()
        .allMatch(row -> row.getP4kValueOrigin() == null);
    assertThat(preview).containsExactly("SKIPPED_MASS_GUARD");
    assertThat(skipped(P4kImportRuns.report(changeRepository, runId))).isEqualTo(preview);
  }

  @NotNull
  private static List<String> skipped(@NotNull List<P4kImportChange> changes) {
    return changes.stream()
        .filter(change -> change.getChangeType() == P4kChangeType.SWEEP_SKIPPED)
        .filter(change -> P4kCatalogue.DEFAULT_MOUNTS.equals(change.getClassName()))
        .map(P4kImportChange::getFieldName)
        .toList();
  }

  @Test
  void mountsTheCatalogueCannotRead_areKept_andReported() {
    runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true);
    Map<UUID, List<Integer>> before = stored(SALVAGE_HEAD);
    ObjectNode root = P4kTestCatalogues.reducedTree();
    row(root, SALVAGE_HEAD)
        .set(
            P4kDefaultMounts.FIELD,
            json("{'state':'unreadable','value':null,'containsEncryptedSource':false}"));

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), true).runId();

    assertThat(before).isNotEmpty();
    assertThat(stored(SALVAGE_HEAD)).isEqualTo(before);
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> P4kDefaultMounts.FIELD.equals(change.getFieldName()))
        .extracting(P4kImportChange::getGuid, P4kImportChange::getNewValue)
        .containsExactly(tuple(SALVAGE_HEAD, "unreadable"));
  }

  @Test
  void aMountCountTheCatalogueCannotRead_keepsTheItemsMounts() {
    runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true);
    Map<UUID, List<Integer>> before = stored(LASER);
    ObjectNode root = P4kTestCatalogues.reducedTree();
    mounts(
        root,
        LASER,
        "{'byVehicle':["
            + vehicle(
                RELIANT,
                "'editable':{'state':'invalid','value':null,'containsEncryptedSource':false},"
                    + "'uneditable':0")
            + "]}");

    runs.apply(P4kTestCatalogues.bytes(root), true);

    assertThat(stored(LASER)).isEqualTo(before);
  }

  @Test
  void mountsWhoseSumNoRowHolds_areKept_andReported() {
    runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true);
    Map<UUID, List<Integer>> before = stored(LASER);
    ObjectNode root = P4kTestCatalogues.reducedTree();
    String most = vehicle(RELIANT, "'editable':2147483647,'uneditable':0");
    mounts(root, LASER, "{'byVehicle':[" + most + "," + most + "]}");
    byte[] catalogue = P4kTestCatalogues.bytes(root);
    List<P4kImportChange> previewed = runs.previewWithReport(catalogue).changes();

    UUID runId = runs.apply(catalogue, true).runId();

    assertThat(stored(LASER)).isNotEmpty().isEqualTo(before);
    for (List<P4kImportChange> report :
        List.of(previewed, P4kImportRuns.report(changeRepository, runId))) {
      assertThat(report)
          .filteredOn(change -> LASER.equals(change.getGuid()))
          .filteredOn(change -> P4kDefaultMounts.FIELD.equals(change.getFieldName()))
          .extracting(P4kImportChange::getNewValue)
          .containsExactly("unreadable");
    }
  }

  @Test
  void aCorrectionOfAnUnreadableCount_changesOnlyThatCountOfTheStoredVehicle() {
    ObjectNode readable = P4kTestCatalogues.reducedTree();
    mounts(
        readable,
        LASER,
        "{'byVehicle':["
            + vehicle(HORNET, "'editable':1,'uneditable':1")
            + ","
            + vehicle(RELIANT, "'editable':1,'uneditable':3")
            + "]}");
    runs.apply(P4kTestCatalogues.bytes(readable), true);
    correct("defaultMounts.vehicles[0].editable", "2");

    runs.apply(P4kTestCatalogues.bytes(withUnreadableEditableOn(RELIANT)), true);

    assertThat(stored(LASER))
        .containsOnly(entry(HORNET, List.of(1, 1)), entry(RELIANT, List.of(2, 3)));
  }

  @Test
  void aCorrectionOfAVehicleTheItemDoesNotStore_writesNothing_andOpensTargetMissing() {
    runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true);
    Map<UUID, List<Integer>> before = stored(LASER);
    assertThat(before).isNotEmpty().doesNotContainKey(UNKNOWN_VEHICLE);
    P4kCorrection correction = correct("defaultMounts.vehicles[0].editable", "2");

    runs.apply(P4kTestCatalogues.bytes(withUnreadableEditableOn(UNKNOWN_VEHICLE)), true);

    assertThat(stored(LASER)).isEqualTo(before);
    assertThat(reasons(correction)).containsExactly(P4kReviewReason.CORRECTION_TARGET_MISSING);
  }

  @Test
  void anIndexedCountMarksItsVehicleAfterAnEmptyMountIsOmitted() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    mounts(
        root,
        LASER,
        "{'byVehicle':["
            + vehicle(HORNET, "'editable':0,'uneditable':0")
            + ","
            + vehicle(RELIANT, "'editable':1,'uneditable':3")
            + "]}");
    String path = "defaultMounts.vehicles[1].editable";
    correct(path, "2");

    runs.apply(P4kTestCatalogues.bytes(root), true);

    var item =
        exchange.rows(ExchangeCatalogVariant.MEMBER).stream()
            .map(ExchangeCatalogItemDto.class::cast)
            .filter(row -> LASER.equals(row.guid()))
            .findFirst()
            .orElseThrow();
    assertThat(item.defaultMounts())
        .singleElement()
        .satisfies(mount -> {
          assertThat(mount.vehicleGuid()).isEqualTo(RELIANT);
          assertThat(mount.editable()).isEqualTo(2);
        });
    assertThat(item.corrections())
        .singleElement()
        .satisfies(marker -> {
          assertThat(marker.exportPath()).isEqualTo(path);
          assertThat(marker.pointer()).isEqualTo("/defaultMounts/0/editable");
          assertThat(marker.raw().asInt()).isEqualTo(1);
        });
  }

  @Test
  void aCorrectionOfOneCount_isStoredBesideTheOtherOne() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    mounts(root, LASER, "{'byVehicle':[" + vehicle(HORNET, "'editable':1,'uneditable':4") + "]}");
    correct("defaultMounts.vehicles[vehicleGuid=" + HORNET + "].editable", "2");

    runs.apply(P4kTestCatalogues.bytes(root), true);

    assertThat(stored(LASER)).containsOnly(entry(HORNET, List.of(2, 4)));
  }

  @ParameterizedTest
  @ValueSource(strings = {"null", "-1"})
  void aCorrectionToNoCount_changesNothing_andOpensTargetMissing(String value) {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    mounts(root, LASER, "{'byVehicle':[" + vehicle(HORNET, "'editable':1,'uneditable':4") + "]}");
    P4kCorrection correction = correct("defaultMounts.vehicles[0].editable", value);

    runs.apply(P4kTestCatalogues.bytes(root), true);

    assertThat(stored(LASER)).containsOnly(entry(HORNET, List.of(1, 4)));
    assertThat(reasons(correction)).containsExactly(P4kReviewReason.CORRECTION_TARGET_MISSING);
  }

  @Test
  void aCorrectionToNoMountOnAReadableList_leavesTheVehicleWithoutARow() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    mounts(
        root,
        LASER,
        "{'byVehicle':["
            + vehicle(HORNET, "'editable':1,'uneditable':4")
            + ","
            + vehicle(RELIANT, "'editable':2,'uneditable':0")
            + "]}");
    byte[] catalogue = P4kTestCatalogues.bytes(root);
    runs.apply(catalogue, true);
    P4kCorrection correction = correct("defaultMounts.vehicles[1].editable", "0");

    runs.apply(catalogue, true);

    assertThat(stored(LASER)).containsOnly(entry(HORNET, List.of(1, 4)));
    assertThat(reasons(correction)).isEmpty();
  }

  @Test
  void aCorrectionToNoMountOnAKeptList_leavesTheVehicleWithoutARow_inEveryFurtherRunToo() {
    ObjectNode readable = P4kTestCatalogues.reducedTree();
    mounts(
        readable,
        LASER,
        "{'byVehicle':["
            + vehicle(HORNET, "'editable':1,'uneditable':1")
            + ","
            + vehicle(RELIANT, "'editable':2,'uneditable':0")
            + "]}");
    runs.apply(P4kTestCatalogues.bytes(readable), true);
    P4kCorrection correction = correct("defaultMounts.vehicles[0].editable", "0");
    byte[] unreadable = P4kTestCatalogues.bytes(withUnreadableEditableOn(RELIANT));

    for (int run = 0; run < 2; run++) {
      List<String> preview = corrected(runs.previewWithReport(unreadable).changes());
      UUID runId = runs.apply(unreadable, true).runId();

      assertThat(stored(LASER)).containsOnly(entry(HORNET, List.of(1, 1)));
      assertThat(preview).containsExactly("defaultMounts.vehicles[0].editable");
      assertThat(corrected(P4kImportRuns.report(changeRepository, runId))).isEqualTo(preview);
      assertThat(reasons(correction)).isEmpty();
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void twoCorrectionsOfAKeptList_giveTheSameMounts_inWhicheverOrderTheyWereMade(
      boolean editableFirst) {
    ObjectNode readable = P4kTestCatalogues.reducedTree();
    mounts(
        readable,
        LASER,
        "{'byVehicle':["
            + vehicle(HORNET, "'editable':1,'uneditable':1")
            + ","
            + vehicle(RELIANT, "'editable':2,'uneditable':5")
            + "]}");
    runs.apply(P4kTestCatalogues.bytes(readable), true);
    List<Runnable> corrections =
        List.of(
            () -> correct("defaultMounts.vehicles[0].editable", "3"),
            () -> correct("defaultMounts.vehicles[0].fixed", "4"));
    (editableFirst ? corrections : corrections.reversed()).forEach(Runnable::run);

    runs.apply(P4kTestCatalogues.bytes(withUnreadableEditableOn(RELIANT)), true);

    assertThat(stored(LASER))
        .containsOnly(entry(HORNET, List.of(1, 1)), entry(RELIANT, List.of(3, 4)));
  }

  @Test
  void theCorrectionsOfAKeptList_readItsStoredRowsOnce() {
    ObjectNode readable = P4kTestCatalogues.reducedTree();
    mounts(
        readable,
        LASER,
        "{'byVehicle':["
            + vehicle(HORNET, "'editable':1,'uneditable':1")
            + ","
            + vehicle(RELIANT, "'editable':2,'uneditable':5")
            + "]}");
    runs.apply(P4kTestCatalogues.bytes(readable), true);
    correct("defaultMounts.vehicles[0].editable", "3");
    correct("defaultMounts.vehicles[0].fixed", "4");
    byte[] unreadable = P4kTestCatalogues.bytes(withUnreadableEditableOn(RELIANT));
    Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    boolean enabled = statistics.isStatisticsEnabled();
    statistics.setStatisticsEnabled(true);
    try {
      statistics.clear();

      runs.previewWithReport(unreadable);

      assertThat(statistics.getQueries())
          .filteredOn(query -> query.contains("GameItemDefaultMount m WHERE m.gameItemId = "))
          .singleElement()
          .satisfies(query ->
              assertThat(statistics.getQueryStatistics(query).getExecutionCount()).isOne());
    } finally {
      statistics.setStatisticsEnabled(enabled);
    }
  }

  @Test
  void aCorrectionOfTheVehicleOnAKeptList_changesNothing_andOpensTargetMissing() {
    ObjectNode readable = P4kTestCatalogues.reducedTree();
    mounts(
        readable, LASER, "{'byVehicle':[" + vehicle(RELIANT, "'editable':2,'uneditable':0") + "]}");
    runs.apply(P4kTestCatalogues.bytes(readable), true);
    P4kCorrection correction =
        correct("defaultMounts.vehicles[0].vehicleGuid", "\"" + IDRIS + "\"");

    runs.apply(P4kTestCatalogues.bytes(withUnreadableEditableOn(RELIANT)), true);

    assertThat(stored(LASER)).containsOnly(entry(RELIANT, List.of(2, 0)));
    assertThat(reasons(correction)).containsExactly(P4kReviewReason.CORRECTION_TARGET_MISSING);
  }

  @Test
  void aCorrectionWhoseSumOverflows_changesNothing_andOpensTargetMissing() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    mounts(
        root,
        LASER,
        "{'byVehicle':["
            + vehicle(HORNET, "'editable':1,'uneditable':4")
            + ","
            + vehicle(HORNET, "'editable':2,'uneditable':0")
            + "]}");
    P4kCorrection correction =
        correct("defaultMounts.vehicles[0].editable", Integer.toString(Integer.MAX_VALUE));

    runs.apply(P4kTestCatalogues.bytes(root), true);

    assertThat(stored(LASER)).containsOnly(entry(HORNET, List.of(3, 4)));
    assertThat(reasons(correction)).containsExactly(P4kReviewReason.CORRECTION_TARGET_MISSING);
  }

  @NotNull
  private static List<String> corrected(@NotNull List<P4kImportChange> changes) {
    return changes.stream()
        .filter(change -> change.getChangeType() == P4kChangeType.CORRECTED)
        .map(P4kImportChange::getFieldName)
        .toList();
  }

  @NotNull
  private List<P4kReviewReason> reasons(@NotNull P4kCorrection correction) {
    return caseRepository.findByReasonIn(P4kReviewReason.CORRECTION_REASONS).stream()
        .filter(reviewCase -> correction.getId().equals(reviewCase.getCorrectionId()))
        .map(P4kReviewCase::getReason)
        .toList();
  }

  @NotNull
  private P4kCorrection correct(@NotNull String path, @NotNull String value) {
    return correctionRepository.saveAndFlush(
        P4kTestCorrections.curators(P4kKind.ITEM, LASER, path, null, value));
  }

  /**
   * Returns the reduced fixture with the laser on one vehicle whose editable mounts it cannot read.
   *
   * @param vehicle the vehicle
   * @return the tree
   */
  @NotNull
  private static ObjectNode withUnreadableEditableOn(@NotNull UUID vehicle) {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    mounts(
        root,
        LASER,
        "{'byVehicle':["
            + vehicle(
                vehicle,
                "'editable':{'state':'invalid','value':null,'containsEncryptedSource':false},"
                    + "'uneditable':0")
            + "]}");
    return root;
  }

  @Test
  void aCompleteItemKind_dropsTheMountsOfAnItemItNoLongerLists() {
    GameItem unlisted = item("Krt Unlisted Turret");
    mountRepository.save(new GameItemDefaultMount(unlisted.getId(), HORNET, 1, 0, null));

    runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true, true);

    assertThat(storedById(unlisted.getId())).isEmpty();
    assertThat(stored(LASER)).isNotEmpty();
  }

  @Test
  void aPartialVehicleSurvey_keepsTheStoredMounts() {
    runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true);
    Map<UUID, List<Integer>> laser = stored(LASER);
    GameItem unlisted = item("Krt Unlisted Turret");
    mountRepository.save(new GameItemDefaultMount(unlisted.getId(), HORNET, 1, 0, null));
    ObjectNode partial = P4kTestCatalogues.reducedTree();
    mounts(
        partial, LASER, "{'byVehicle':[" + vehicle(RELIANT, "'editable':1,'uneditable':0") + "]}");
    for (JsonNode completeness : partial.get("catalog").get("completeness")) {
      if (P4kCatalogue.LOADOUTS.equals(completeness.get("path").asString())) {
        ((ObjectNode) completeness).put("selection", "selectedShips");
      }
    }

    runs.apply(P4kTestCatalogues.bytes(partial), true);

    assertThat(stored(LASER)).isEqualTo(laser);
    assertThat(storedById(unlisted.getId())).containsOnly(entry(HORNET, List.of(1, 0)));
  }

  @Test
  void anUnknownState_isReportedOnTheItem_andAPreviewWritesNothing() {
    runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true);
    Map<UUID, List<Integer>> laser = stored(LASER);
    int baseline =
        runs.preview(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE))
            .items()
            .unknownValues();
    ObjectNode root = P4kTestCatalogues.reducedTree();
    mounts(
        root,
        LASER,
        "{'editable':1,'lockedFlags':2,'byVehicle':["
            + vehicle(HORNET, "'editable':1,'uneditable':0")
            + "]}");

    P4kImportResultDto preview = runs.preview(P4kTestCatalogues.bytes(root));

    assertThat(preview.items().unknownValues()).isEqualTo(baseline + 1);
    assertThat(stored(LASER)).isEqualTo(laser);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), true, true).runId();

    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> P4kDefaultMounts.FIELD.equals(change.getFieldName()))
        .extracting(
            P4kImportChange::getKind,
            P4kImportChange::getChangeType,
            P4kImportChange::getClassName,
            P4kImportChange::getNewValue)
        .containsExactly(
            tuple(P4kKind.ITEM, P4kChangeType.UNKNOWN_VALUE, "VNCL_LaserCannon_S1", "lockedFlags"));
    assertThat(stored(LASER)).containsOnly(entry(HORNET, List.of(1, 0)));
  }

  @Test
  void anItemMerge_movesTheMountsOntoTheSurvivor_keepingTheSurvivorsRowOfASharedVehicle() {
    GameItem retired = item("Krt Retired Turret");
    GameItem survivor = item("Krt Surviving Turret");
    mountRepository.save(new GameItemDefaultMount(retired.getId(), HORNET, 1, 0, null));
    mountRepository.save(new GameItemDefaultMount(retired.getId(), RELIANT, 0, 2, null));
    mountRepository.save(new GameItemDefaultMount(survivor.getId(), RELIANT, 0, 5, null));
    mountRepository.flush();

    int moved = reassignments.defaultMounts(retired.getId(), survivor.getId());

    assertThat(moved).isEqualTo(1);
    assertThat(storedById(survivor.getId()))
        .containsOnly(entry(HORNET, List.of(1, 0)), entry(RELIANT, List.of(0, 5)));
    assertThat(storedById(retired.getId())).containsOnly(entry(RELIANT, List.of(0, 2)));
  }

  /**
   * Reads the stored mounts of a catalogue item.
   *
   * @param guid the item's P4K GUID
   * @return the editable and fixed mounts per vehicle GUID
   */
  @NotNull
  private Map<UUID, List<Integer>> stored(@NotNull UUID guid) {
    return storedById(gameItemRepository.findByP4kUuid(guid).orElseThrow().getId());
  }

  /**
   * Reads the stored mounts of an item row.
   *
   * @param itemId the item's id
   * @return the editable and fixed mounts per vehicle GUID
   */
  @NotNull
  private Map<UUID, List<Integer>> storedById(@NotNull UUID itemId) {
    return mountRepository.findAllMounts().stream()
        .filter(row -> itemId.equals(row.getGameItemId()))
        .collect(
            Collectors.toMap(
                GameItemDefaultMountRepository.StoredMount::getVehicleGuid,
                row -> List.of(row.getEditableMounts(), row.getFixedMounts())));
  }

  /**
   * Saves an item no catalogue lists.
   *
   * @param name the name
   * @return the saved item
   */
  @NotNull
  private GameItem item(@NotNull String name) {
    GameItem item = new GameItem();
    item.setName(name);
    return gameItemRepository.save(item);
  }

  /**
   * Finds the {@code items} row of a GUID in a reduced tree.
   *
   * @param root the envelope
   * @param guid the item's GUID
   * @return the row
   */
  @NotNull
  private static ObjectNode row(@NotNull ObjectNode root, @NotNull UUID guid) {
    for (JsonNode row : root.get("catalog").get("items")) {
      if (guid.toString().equals(row.get("guid").get("value").asString())) {
        return (ObjectNode) row;
      }
    }
    throw new IllegalArgumentException("No item " + guid);
  }

  /**
   * Replaces an item's {@code defaultMountEditability} cell with a present one.
   *
   * @param root the envelope
   * @param guid the item's GUID
   * @param value the cell's value, with single quotes for double quotes
   */
  private static void mounts(@NotNull ObjectNode root, @NotNull UUID guid, @NotNull String value) {
    row(root, guid)
        .set(
            P4kDefaultMounts.FIELD,
            json("{'state':'present','value':" + value + ",'containsEncryptedSource':false}"));
  }

  /**
   * Writes one {@code byVehicle[]} row.
   *
   * @param vehicle the vehicle GUID
   * @param counts the count fields, with single quotes for double quotes
   * @return the row's JSON with single quotes
   */
  @NotNull
  private static String vehicle(@NotNull UUID vehicle, @NotNull String counts) {
    return "{'vehicleRecordIndex':1,'vehicleGuid':'" + vehicle + "'," + counts + "}";
  }

  /**
   * Parses JSON written with single quotes.
   *
   * @param text the JSON with single quotes for double quotes
   * @return the tree
   */
  @NotNull
  private static JsonNode json(@NotNull String text) {
    return MAPPER.readTree(text.replace('\'', '"'));
  }
}
