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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * Each P4K-matched material takes its group from the catalogue; a material the game files know left
 * without one opens a review case the admin resolves with an existing group, one the game files
 * lack opens none, and an admin category goes once no material uses it (REQ-P4K-025, REQ-P4K-074,
 * owner decisions on the category mapping and on N1).
 */
@SpringBootTest
@Transactional
class P4kMaterialGroupReviewTest {

  private static final UUID BORASE = UUID.fromString("001c7bc6-2bb6-4f66-a8ef-a1c63e80ffc5");
  private static final UUID MINERAL = UUID.fromString("8e17c99b-1bf6-49cb-838e-e7eb72a9088f");
  private static final UUID ADMIN = UUID.fromString("00000000-0000-0000-0000-00000000a4d1");

  /** A record of the fixture whose resource group the catalogue does not list. */
  private static final String UNGROUPED_RECORD = "Ouratite";

  /** A resource type no group lists. */
  private static final UUID GROUPLESS_TYPE =
      UUID.fromString("0f000000-0000-4000-8000-0000000c0f01");

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private MaterialCategoryRepository categoryRepository;
  @Autowired private MaterialRepository materialRepository;
  @Autowired private P4kReviewCaseRepository reviewCaseRepository;
  @Autowired private P4kReviewService reviewService;
  @Autowired private P4kCorrectionRepository correctionRepository;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  private static byte[] withMineral() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kCommodityFixtures.resourceGroup(root, MINERAL, "Mineral", "Mineral", "Mineral");
    P4kReducedRecords.commodityPresentation(root, BORASE).put("typeGuid", MINERAL.toString());
    return P4kTestCatalogues.bytes(root);
  }

  private MaterialCategory adminCategory(String name) {
    MaterialCategory category = new MaterialCategory();
    category.setName(name);
    return categoryRepository.save(category);
  }

  private Material material(String name, MaterialCategory category) {
    Material material = new Material();
    material.setName(name);
    material.setType(MaterialType.RAW);
    material.setCategory(category);
    return materialRepository.save(material);
  }

  private P4kReviewCase groupCase(Material material) {
    return reviewCaseRepository
        .findByKindAndGuidAndReason(
            P4kKind.COMMODITY,
            P4kMaterialGroupReview.caseGuid(material.getName()),
            P4kReviewReason.NO_RESOURCE_GROUP)
        .orElseThrow();
  }

  @Test
  void aMatchedMaterialTakesItsRecordsGroup_andItsAdminCategoryGoesOnceUnused() {
    MaterialCategory erz = adminCategory("Erz");
    Material borase = material("Borase", erz);

    runs.apply(withMineral(), false);

    assertThat(borase.getCategory().getP4kUuid()).isEqualTo(MINERAL);
    assertThat(categoryRepository.findById(erz.getId())).isEmpty();
    assertThat(
            reviewCaseRepository.findByKindAndGuidAndReason(
                P4kKind.COMMODITY,
                P4kMaterialGroupReview.caseGuid(borase.getName()),
                P4kReviewReason.NO_RESOURCE_GROUP))
        .isEmpty();
  }

  @Test
  void aMaterialLeftWithoutAGroup_opensACase_andKeepsItsAdminCategoryReadable() {
    MaterialCategory erz = adminCategory("Raffiniertes Erz");
    Material ungrouped = material(UNGROUPED_RECORD, erz);

    runs.apply(withMineral(), false);

    assertThat(groupCase(ungrouped).getStatus()).isEqualTo(P4kReviewStatus.OPEN);
    assertThat(ungrouped.getCategory()).isEqualTo(erz);
    assertThat(categoryRepository.findById(erz.getId())).isPresent();
  }

  @Test
  void aMaterialTheGameFilesLack_opensNoCase() {
    Material unknown = material("Not In The Game", null);

    runs.apply(withMineral(), false);

    assertThat(
            reviewCaseRepository.findByKindAndGuidAndReason(
                P4kKind.COMMODITY,
                P4kMaterialGroupReview.caseGuid(unknown.getName()),
                P4kReviewReason.NO_RESOURCE_GROUP))
        .isEmpty();
  }

  @Test
  void theAdminAssignsAnExistingGroup_andTheNextApplyLeavesTheCaseResolved() {
    Material unknown = material(UNGROUPED_RECORD, null);
    runs.apply(withMineral(), false);
    MaterialCategory mineral = categoryRepository.findByP4kUuid(MINERAL).orElseThrow();
    P4kReviewCase open = groupCase(unknown);

    P4kReviewCaseDto resolved =
        reviewService.resolve(
            open.getId(),
            P4kReviewResolution.ASSIGN,
            mineral.getId(),
            null,
            open.getVersion(),
            ADMIN);
    runs.apply(withMineral(), false);

    assertThat(resolved.status()).isEqualTo(P4kReviewStatus.REVIEWED);
    assertThat(unknown.getCategory()).isEqualTo(mineral);
    assertThat(correctionRepository.findAll())
        .singleElement()
        .satisfies(correction -> {
          assertThat(correction.getKind()).isEqualTo(P4kKind.COMMODITY);
          assertThat(correction.getRecordGuid()).isEqualTo(unknown.getP4kUuid());
          assertThat(correction.getFieldPath()).isEqualTo("typeGuid");
          assertThat(correction.getCorrectedValue()).isEqualTo('"' + MINERAL.toString() + '"');
          assertThat(correction.getSource()).isEqualTo(P4kCorrectionSource.CURATOR);
          assertThat(correction.getCreatedBy()).isEqualTo(ADMIN);
        });
    assertThat(groupCase(unknown).getResolution()).isEqualTo(P4kReviewResolution.ASSIGN);
  }

  @Test
  void assigningAGroupToAMaterialThatNoLongerExists_isRefused_andLeavesTheCaseOpen() {
    Material gone = material(UNGROUPED_RECORD, null);
    runs.apply(withMineral(), false);
    MaterialCategory mineral = categoryRepository.findByP4kUuid(MINERAL).orElseThrow();
    P4kReviewCase open = groupCase(gone);
    materialRepository.delete(gone);
    materialRepository.flush();

    assertThatThrownBy(() ->
            reviewService.resolve(
                open.getId(),
                P4kReviewResolution.ASSIGN,
                mineral.getId(),
                null,
                open.getVersion(),
                ADMIN))
        .isInstanceOf(BadRequestException.class);
    assertThat(open.getStatus()).isEqualTo(P4kReviewStatus.OPEN);
    assertThat(open.getResolvedBy()).isNull();
  }

  @Test
  void aMaterialThatVanishesIsExcludedFromTheGroupReviewInPreviewAndApply() {
    Material vanished = material("Vanished P4K commodity", null);
    vanished.setP4kUuid(UUID.randomUUID());
    vanished.setScwikiUuid(GROUPLESS_TYPE);
    List<UUID> listed = P4kSweepFixtures.guids(19);
    listed.forEach(guid -> material("Sweep " + guid, null).setP4kUuid(guid));
    ObjectNode root = P4kTestCatalogues.tree();
    P4kCommodityFixtures.resourceType(root, GROUPLESS_TYPE, "Groupless", "Groupless", null);
    P4kSweepFixtures.listOnlyCommodities(root, BORASE, listed);
    byte[] payload = P4kTestCatalogues.bytes(root);
    P4kReducedRecords.partial(root, P4kReducedRecords.COMMODITIES);
    runs.apply(P4kTestCatalogues.bytes(root), false);
    P4kReviewCase open = groupCase(vanished);
    assertThat(open.getStatus()).isEqualTo(P4kReviewStatus.OPEN);

    assertThat(runs.previewWithReport(payload).changes())
        .anyMatch(change ->
            change.getChangeType() == P4kChangeType.VANISHED
                && vanished.getP4kUuid().equals(change.getGuid()))
        .noneMatch(change ->
            change.getChangeType() == P4kChangeType.REVIEW
                && open.getGuid().equals(change.getGuid()));

    runs.apply(payload, false);

    assertThat(vanished.getP4kDeletedAt()).isNotNull();
    assertThat(groupCase(vanished).getStatus()).isEqualTo(P4kReviewStatus.REVIEWED);
    assertThat(groupCase(vanished).getResolution()).isEqualTo(P4kReviewResolution.RESOLVED);
  }

  @Test
  void assigningAnAdminCategory_orKeepingAGroupCase_isRefused() {
    MaterialCategory erz = adminCategory("Erz");
    Material unknown = material(UNGROUPED_RECORD, erz);
    runs.apply(withMineral(), false);
    P4kReviewCase open = groupCase(unknown);

    assertThatThrownBy(() ->
            reviewService.resolve(
                open.getId(),
                P4kReviewResolution.ASSIGN,
                erz.getId(),
                null,
                open.getVersion(),
                ADMIN))
        .isInstanceOf(BadRequestException.class);
    assertThatThrownBy(() ->
            reviewService.resolve(
                open.getId(), P4kReviewResolution.KEEP, null, null, open.getVersion(), ADMIN))
        .isInstanceOf(BadRequestException.class);
  }
}
