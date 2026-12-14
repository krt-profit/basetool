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

import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.ENCRYPTED;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.UNENCRYPTED;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * An APPLY stores the origin of every commodity, resource-group and blueprint-category value it
 * states, bound to the value, and a preview stores none (REQ-P4K-085).
 */
@SpringBootTest
@Transactional
class P4kResourceValueOriginImportTest {

  /** The import fixture's Borase, of group {@link #METAL}. */
  private static final UUID BORASE = UUID.fromString("001c7bc6-2bb6-4f66-a8ef-a1c63e80ffc5");

  /** The resource group {@code Metal}. */
  private static final UUID METAL = UUID.fromString("9b28b2e4-7df3-43f3-a69a-d82b119e25bf");

  /** The resource group {@code UnrefinedOres}, a placeholder name under {@link #METAL}. */
  private static final UUID UNREFINED_ORES =
      UUID.fromString("36623177-cbc4-48a2-b95e-f893a861ca42");

  /** The resource group {@code Nonmetal}, the one group of the type {@link #OURATITE}. */
  private static final UUID NONMETAL = UUID.fromString("4d3f31f7-feab-488c-8f36-ac7c8c4012b8");

  /** The resource type {@code Ouratite} of the reduced fixture. */
  private static final UUID OURATITE = UUID.fromString("989f9b73-f636-4f35-a81d-579dcbe3f0ab");

  /** The blueprint category {@code FPSArmours}. */
  private static final UUID FPS_ARMOURS = UUID.fromString("35b0267e-cce0-46cc-a3ec-250271fe2ef3");

  /** A commodity Borase refines into in a test. */
  private static final UUID REFINED = UUID.fromString("0f000000-0000-4000-8000-00000000c001");

  /** The {@code ResourceType} of {@link #REFINED}. */
  private static final UUID REFINED_SUBTYPE =
      UUID.fromString("0f000000-0000-4000-8000-00000000c002");

  /** The marker p4kx writes on each sourced cell. */
  private static final String MARKER = "containsEncryptedSource";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private MaterialRepository materialRepository;
  @Autowired private MaterialCategoryRepository groupRepository;
  @Autowired private BlueprintCategoryRepository categoryRepository;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesTheOriginOfEveryCommodityValueItStates() {
    Material borase = material("Borase");

    runs.apply(P4kTestCatalogues.bytes(withMetal()), false);

    P4kValueOrigins origins = borase.getP4kValueOrigins();
    assertThat(borase.getCategory()).isEqualTo(groupRepository.findByP4kUuid(METAL).orElseThrow());
    assertThat(origins.originOf("name", borase.getName())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("name_de", borase.getNameDe())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("category_id", borase.getCategory())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("density_g_per_cc", borase.getDensityGramPerCc()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("p4k_subtype_uuid", borase.getP4kSubtypeUuid()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("description", borase.getDescription())).isEqualTo(UNENCRYPTED);
    assertThat(origins.columns()).doesNotContainKeys("type", "refined_material_id");
  }

  @Test
  void anEncryptedDensity_isStoredAsEncrypted() {
    Material borase = material("Borase");
    ObjectNode root = withMetal();
    ((ObjectNode)
            P4kReducedRecords.commodityPresentation(root, BORASE)
                .get("densityGramsPerCubicCentimetre"))
        .put(MARKER, true);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    P4kValueOrigins origins = borase.getP4kValueOrigins();
    assertThat(origins.originOf("density_g_per_cc", borase.getDensityGramPerCc()))
        .isEqualTo(ENCRYPTED);
    assertThat(origins.originOf("category_id", borase.getCategory())).isEqualTo(UNENCRYPTED);
  }

  @Test
  void aRefinedLink_andTheTypesItSets_takeTheStrictestOriginOfTheJoin() {
    Material borase = material("Borase");
    ObjectNode root = withMetal();
    P4kCommodityFixtures.commodity(
        root, REFINED, "borase_refined", "Refined Borase", REFINED_SUBTYPE, null);
    ((ObjectNode) P4kReducedRecords.commodityPresentation(root, BORASE).get("refinedSubtypeGuid"))
        .put("value", REFINED_SUBTYPE.toString());

    runs.apply(P4kTestCatalogues.bytes(root), false);

    Material refined = materialRepository.findByP4kUuid(REFINED).orElseThrow();
    assertThat(borase.getType()).isEqualTo(MaterialType.RAW);
    assertThat(borase.getRefinedMaterial()).isEqualTo(refined);
    assertThat(refined.getType()).isEqualTo(MaterialType.REFINED);
    assertThat(borase.getP4kValueOrigins().originOf("type", MaterialType.RAW))
        .isEqualTo(UNENCRYPTED);
    assertThat(borase.getP4kValueOrigins().originOf("refined_material_id", refined))
        .isEqualTo(ENCRYPTED);
    assertThat(refined.getP4kValueOrigins().originOf("type", MaterialType.REFINED))
        .isEqualTo(ENCRYPTED);
  }

  @Test
  void anApply_storesTheOriginOfEveryGroupValueItStates() {
    runs.apply(P4kTestCatalogues.bytes(P4kTestCatalogues.reducedTree()), false);

    MaterialCategory ores = groupRepository.findByP4kUuid(UNREFINED_ORES).orElseThrow();
    MaterialCategory metal = groupRepository.findByP4kUuid(METAL).orElseThrow();
    P4kValueOrigins origins = ores.getP4kValueOrigins();
    assertThat(ores.getParent()).isEqualTo(metal);
    assertThat(origins.originOf("name", ores.getName())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("class_name", ores.getClassName())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("parent_id", metal)).isEqualTo(UNENCRYPTED);
    assertThat(metal.getP4kValueOrigins().originOf("name_de", metal.getNameDe()))
        .isEqualTo(UNENCRYPTED);
    assertThat(metal.getP4kValueOrigins().columns()).doesNotContainKey("parent_id");
  }

  @Test
  void aLaterRun_restatesAnUnchangedValueUnderItsNewOrigin() {
    runs.apply(P4kTestCatalogues.bytes(P4kTestCatalogues.reducedTree()), false);
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode)
            P4kReducedRecords.resourceGroupParent(root, UNREFINED_ORES)
                .get("parent")
                .get("value")
                .get("guid"))
        .put(MARKER, true);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    MaterialCategory ores = groupRepository.findByP4kUuid(UNREFINED_ORES).orElseThrow();
    assertThat(ores.getP4kValueOrigins().originOf("parent_id", ores.getParent()))
        .isEqualTo(ENCRYPTED);
    assertThat(ores.getP4kValueOrigins().originOf("class_name", ores.getClassName()))
        .isEqualTo(UNENCRYPTED);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aMaterialTakingItsTypesGroup_carriesTheOriginOfTheTypesGroupList(boolean encrypted) {
    Material ouratite = material("Ouratite");
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ObjectNode type =
        P4kReducedRecords.row(root, "definitions.resourceTypes", "guid", OURATITE.toString());
    ((ObjectNode) type.get("groupGuids")).put(MARKER, encrypted);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(ouratite.getCategory())
        .isEqualTo(groupRepository.findByP4kUuid(NONMETAL).orElseThrow());
    assertThat(ouratite.getP4kValueOrigins().originOf("category_id", ouratite.getCategory()))
        .isEqualTo(encrypted ? ENCRYPTED : UNENCRYPTED);
  }

  @Test
  void aCreatedCategory_storesTheOriginOfItsClassName() {
    runs.apply(P4kTestCatalogues.bytes(P4kTestCatalogues.reducedTree()), false);

    BlueprintCategory category = categoryRepository.findByP4kUuid(FPS_ARMOURS).orElseThrow();
    assertThat(category.getP4kValueOrigins().originOf("class_name", category.getClassName()))
        .isEqualTo(UNENCRYPTED);
    assertThat(category.getP4kValueOrigins().columns()).doesNotContainKeys("name", "name_de");
  }

  @Test
  void aPreview_storesNoOrigin() {
    Material borase = material("Borase");
    runs.apply(P4kTestCatalogues.bytes(withMetal()), false);
    borase.setP4kValueOrigins(P4kValueOrigins.NONE);
    materialRepository.saveAndFlush(borase);
    MaterialCategory metal = groupRepository.findByP4kUuid(METAL).orElseThrow();
    metal.setP4kValueOrigins(P4kValueOrigins.NONE);
    groupRepository.saveAndFlush(metal);

    runs.preview(P4kTestCatalogues.bytes(withMetal()));

    assertThat(materialRepository.findByP4kUuid(BORASE).orElseThrow().getP4kValueOrigins())
        .isEqualTo(P4kValueOrigins.NONE);
    assertThat(groupRepository.findByP4kUuid(METAL).orElseThrow().getP4kValueOrigins())
        .isEqualTo(P4kValueOrigins.NONE);
  }

  /**
   * Builds the import fixture with the group {@code Metal} that Borase names, the group's cells
   * written without markers.
   *
   * @return the catalogue tree
   */
  @NotNull
  private static ObjectNode withMetal() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kCommodityFixtures.resourceGroup(root, METAL, "Metal", "Metal", "Metall", null);
    return root;
  }

  @NotNull
  private Material material(@NotNull String name) {
    Material material = new Material();
    material.setName(name);
    material.setType(MaterialType.RAW);
    return materialRepository.save(material);
  }
}
