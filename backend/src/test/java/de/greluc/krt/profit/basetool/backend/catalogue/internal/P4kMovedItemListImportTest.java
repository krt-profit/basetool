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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.assertj.core.groups.Tuple;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * A correction in a list the run keeps reaches the row its item has once the run moved the rows to
 * the records their own facts name (REQ-P4K-055, REQ-P4K-092).
 */
@SpringBootTest
@Transactional
class P4kMovedItemListImportTest {

  /** The record the stored item is first matched with. */
  private static final UUID OLD = UUID.fromString("6a1f0c52-3b7e-4f0d-9a34-2f5f6d1c8e01");

  /** The record the stored item's class name names. */
  private static final UUID NEW = UUID.fromString("6a1f0c52-3b7e-4f0d-9a34-2f5f6d1c8e02");

  private static final long OLD_INDEX = P4kCellSpecimen.FIRST_RECORD;
  private static final long NEW_INDEX = OLD_INDEX + P4kCellSpecimen.RECORDS;

  /** A cell without which the list of fire modes cannot be read. */
  private static final P4kCellSpecimen.Cell UNREAD =
      new P4kCellSpecimen.Cell(
          "projections.weaponCombatBases",
          0,
          "/model/value/values/projectilesPerDischarge",
          P4kCellSpecimen.Fault.UNREADABLE);

  private static final double CORRECTED = 1234;

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private GameItemWeaponModeRepository modeRepository;
  @Autowired private EntityManager entityManager;

  private final P4kCellSpecimen specimen = new P4kCellSpecimen();
  private P4kImportRuns runs;
  private UUID mover;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
    mover = item("Mover", OLD, null);
    ObjectNode root = P4kTestCatalogues.tree();
    specimen.addTo(root, OLD, OLD_INDEX, List.of());
    runs.apply(P4kTestCatalogues.bytes(root), false);
    entityManager.flush();
    entityManager.clear();
    gameItemRepository.findById(mover).orElseThrow().setClassName("krt_specimen_" + NEW_INDEX);
    entityManager.flush();
  }

  @Test
  void aCorrectionOfTheRecordAnItemMovesTo_reachesItsStoredList_inTheSameRun() {
    P4kCorrection correction = correct(NEW);
    ObjectNode root = P4kTestCatalogues.tree();
    specimen.addTo(root, NEW, NEW_INDEX, List.of(UNREAD));

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(gameItemRepository.findByP4kUuid(NEW).orElseThrow().getId()).isEqualTo(mover);
    assertThat(modes(mover).getFirst().getFireRate()).isEqualTo(CORRECTED);
    assertThat(reasons(correction)).isEmpty();
  }

  @Test
  void aCorrectionOfTheRecordAnItemLeaves_doesNotBringItsListToTheNextItem() {
    final UUID successor = item("Successor", null, "krt_specimen_" + OLD_INDEX);
    P4kCorrection correction = correct(OLD);
    ObjectNode root = P4kTestCatalogues.tree();
    specimen.addTo(root, OLD, OLD_INDEX, List.of(UNREAD));
    specimen.addTo(root, NEW, NEW_INDEX, List.of());

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(gameItemRepository.findByP4kUuid(NEW).orElseThrow().getId()).isEqualTo(mover);
    assertThat(gameItemRepository.findByP4kUuid(OLD).orElseThrow().getId()).isEqualTo(successor);
    assertThat(modes(successor)).isEmpty();
    assertThat(modes(mover).getFirst().getFireRate()).isNotEqualTo(CORRECTED);
    assertThat(reasons(correction)).containsExactly(P4kReviewReason.CORRECTION_TARGET_MISSING);
  }

  @Test
  void aPreview_reportsTheMoveAsTheApplyDoes() {
    item("Successor", null, "krt_specimen_" + OLD_INDEX);
    correct(NEW);
    ObjectNode root = P4kTestCatalogues.tree();
    specimen.addTo(root, OLD, OLD_INDEX, List.of());
    specimen.addTo(root, NEW, NEW_INDEX, List.of(UNREAD));
    byte[] file = P4kTestCatalogues.bytes(root);

    final P4kImportService.P4kPreview preview = runs.previewWithReport(file);
    assertThat(gameItemRepository.findById(mover).orElseThrow().getP4kUuid()).isEqualTo(OLD);
    P4kImportResultDto applied = runs.apply(file, true);

    assertThat(gameItemRepository.findByP4kUuid(NEW).orElseThrow().getId()).isEqualTo(mover);
    assertThat(preview.result().items()).isEqualTo(applied.items());
    assertThat(preview.result().sweeps()).isEqualTo(applied.sweeps());
    assertThat(rows(preview.changes()))
        .isNotEmpty()
        .isEqualTo(rows(P4kImportRuns.report(changeRepository, applied.runId())));
  }

  @NotNull
  private static List<Tuple> rows(@NotNull List<P4kImportChange> changes) {
    return changes.stream()
        .map(change ->
            tuple(
                change.getKind(),
                change.getChangeType(),
                change.getGuid(),
                change.getClassName(),
                change.getFieldName(),
                change.getOldValue(),
                change.getNewValue()))
        .toList();
  }

  @NotNull
  private P4kCorrection correct(@NotNull UUID record) {
    return correctionRepository.saveAndFlush(
        P4kTestCorrections.curators(
            P4kKind.ITEM,
            record,
            "stats.weapon.fireModes[0].fireRate",
            null,
            Double.toString(CORRECTED)));
  }

  @NotNull
  private UUID item(@NotNull String name, @Nullable UUID guid, @Nullable String className) {
    GameItem item = new GameItem();
    item.setName(name);
    item.setP4kUuid(guid);
    item.setClassName(className);
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    return gameItemRepository.saveAndFlush(item).getId();
  }

  @NotNull
  private List<GameItemWeaponMode> modes(@NotNull UUID item) {
    entityManager.flush();
    entityManager.clear();
    return modeRepository.findByGameItemIdOrderByPosition(item);
  }

  @NotNull
  private List<P4kReviewReason> reasons(@NotNull P4kCorrection correction) {
    return caseRepository.findByReasonIn(P4kReviewReason.CORRECTION_REASONS).stream()
        .filter(reviewCase -> correction.getId().equals(reviewCase.getCorrectionId()))
        .map(P4kReviewCase::getReason)
        .toList();
  }
}
