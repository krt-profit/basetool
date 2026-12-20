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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * A material's resource group and refined material follow the P4K, which a curator's correction of
 * the commodity record changes on every APPLY; the admin edit no longer changes them on a P4K-known
 * material (REQ-P4K-024, REQ-P4K-025).
 */
@SpringBootTest
@Transactional
class P4kMaterialCorrectionTest {

  private static final UUID BORASE = UUID.fromString("001c7bc6-2bb6-4f66-a8ef-a1c63e80ffc5");
  private static final UUID MINERAL = UUID.fromString("8e17c99b-1bf6-49cb-838e-e7eb72a9088f");
  private static final UUID METAL = UUID.fromString("8e17c99b-1bf6-49cb-838e-e7eb72a90890");

  /** The curator every correction of these tests is made by. */
  private static final UUID CURATOR = UUID.fromString("00000000-0000-0000-0000-00000000c0de");

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private MaterialCategoryRepository categoryRepository;
  @Autowired private MaterialRepository materialRepository;
  @Autowired private P4kReviewCaseRepository reviewCaseRepository;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private MaterialService materialService;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  /** The fixture with Borase in the group Mineral, a child of Metal. */
  private static byte[] withGroups() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kCommodityFixtures.resourceGroup(root, METAL, "Metal", "Metal", "Metal");
    P4kCommodityFixtures.resourceGroup(root, MINERAL, "Mineral", "Mineral", "Mineral", METAL);
    P4kReducedRecords.commodityPresentation(root, BORASE).put("typeGuid", MINERAL.toString());
    return P4kTestCatalogues.bytes(root);
  }

  private Material material(String name, @Nullable UUID p4kUuid) {
    Material material = new Material();
    material.setName(name);
    material.setType(MaterialType.RAW);
    material.setP4kUuid(p4kUuid);
    return materialRepository.saveAndFlush(material);
  }

  /**
   * Stores a curator's live correction of Borase's commodity record.
   *
   * @param path the field path
   * @param guid the corrected GUID
   */
  private void correctBorase(@NotNull String path, @NotNull UUID guid) {
    P4kCorrection correction = new P4kCorrection();
    correction.setKind(P4kKind.COMMODITY);
    correction.setRecordGuid(BORASE);
    correction.setFieldPath(path);
    correction.setSource(P4kCorrectionSource.CURATOR);
    correction.setCorrectedValue('"' + guid.toString() + '"');
    correction.setCreatedBy(CURATOR);
    correction.setReasonDe("Die Gruppe ist falsch.");
    correction.setReasonEn("The group is wrong.");
    correctionRepository.saveAndFlush(correction);
  }

  @Test
  void aCorrectedGroup_holdsOnEveryApply() {
    Material borase = material("Borase", BORASE);
    runs.apply(withGroups(), false);
    assertThat(borase.getCategory().getP4kUuid()).isEqualTo(MINERAL);

    correctBorase("typeGuid", METAL);
    runs.apply(withGroups(), false);
    runs.apply(withGroups(), false);

    assertThat(borase.getCategory().getP4kUuid()).isEqualTo(METAL);
    assertThat(
            reviewCaseRepository.findByKindAndGuidAndReason(
                P4kKind.COMMODITY,
                P4kMaterialGroupReview.caseGuid(borase.getName()),
                P4kReviewReason.NO_RESOURCE_GROUP))
        .isEmpty();
  }

  @Test
  void theAdminEdit_refusesToChangeTheGroupOfAP4kKnownMaterial() {
    Material borase = material("Borase", BORASE);
    runs.apply(withGroups(), false);
    materialRepository.flush();
    MaterialCategory metal = categoryRepository.findByP4kUuid(METAL).orElseThrow();
    Material edit = new Material();
    edit.setName(borase.getName());
    edit.setType(borase.getType());
    edit.setQuantityType(borase.getQuantityType());
    edit.setIsManualRawMaterial(borase.getIsManualRawMaterial());
    edit.setIsJobOrder(borase.getIsJobOrder());
    edit.setCategory(metal);
    edit.setVersion(borase.getVersion());

    assertThatThrownBy(() -> materialService.updateMaterial(borase.getId(), edit))
        .isInstanceOf(BadRequestException.class);
    assertThat(borase.getCategory().getP4kUuid()).isEqualTo(MINERAL);
  }

  @Test
  void aCorrectedRefinedSubtype_linksTheMaterialItJoins() {
    Material borase = material("Borase", null);
    Material aslarite = material("Aslarite", null);

    correctBorase("refinedSubtypeGuid", P4kTestCatalogues.ASLARITE);
    runs.apply(P4kTestCatalogues.bytes(P4kTestCatalogues.tree()), false);

    assertThat(borase.getRefinedMaterial()).isEqualTo(aslarite);
    assertThat(aslarite.getType()).isEqualTo(MaterialType.REFINED);
  }
}
