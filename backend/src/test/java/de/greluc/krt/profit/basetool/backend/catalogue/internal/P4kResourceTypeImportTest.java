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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * The resource types of the P4K catalogue are imported by GUID with their default cargo box check
 * and their default cargo containers in order (REQ-P4K-113), from the reduced LIVE fixture's three
 * types.
 */
@SpringBootTest
@Transactional
class P4kResourceTypeImportTest {

  private static final UUID ORE_TUNGSTEN = UUID.fromString("addc9aa4-5d2d-4c0d-b01b-ad2b2e50a5d6");
  private static final UUID TUNGSTEN = UUID.fromString("60f116f4-c02a-45b2-9ded-333747795124");
  private static final String ORE_TUNGSTEN_CLASS = "Ore_Tungsten";
  private static final String GUID = "guid";
  private static final String CARGO_BOX_CHECK = "validateDefaultCargoBox";
  private static final String CONTAINERS = "defaultCargoContainers";
  private static final String ENCRYPTED_MARKER = "containsEncryptedSource";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private ResourceTypeRepository resourceTypeRepository;
  @Autowired private P4kCorrectionRepository corrections;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesEveryTypeWithItsContainersInOrder_keepingASlotWithoutEntityClass() {
    runs.apply(liveCatalogue(), true);

    assertThat(resourceTypeRepository.findAll())
        .extracting(ResourceType::getClassName)
        .contains("Tungsten", "Ouratite", ORE_TUNGSTEN_CLASS);
    ResourceType ore = stored(ORE_TUNGSTEN);
    assertThat(ore.getClassName()).isEqualTo(ORE_TUNGSTEN_CLASS);
    assertThat(ore.getValidateDefaultCargoBox()).isTrue();
    assertThat(ore.getCargoContainers())
        .extracting(ResourceTypeCargoContainer::slot)
        .containsExactly(
            "one_eighthSCU",
            "one_quarterSCU",
            "one_halfSCU",
            "oneSCU",
            "twoSCU",
            "fourSCU",
            "eightSCU",
            "sixteenSCU",
            "twentyFourSCU",
            "thirtyTwoSCU");
    assertThat(ore.getCargoContainers().getFirst())
        .as("a slot that names no entity class keeps its place")
        .isEqualTo(
            new ResourceTypeCargoContainer("one_eighthSCU", null, P4kValueOrigin.UNENCRYPTED));
    assertThat(ore.getCargoContainers().get(3))
        .isEqualTo(
            new ResourceTypeCargoContainer(
                "oneSCU",
                UUID.fromString("ffea8c03-60a0-4d6f-b2ee-d847e084a8f6"),
                P4kValueOrigin.UNENCRYPTED));
    assertThat(stored(TUNGSTEN).getCargoContainers().getFirst().entityClassGuid())
        .isEqualTo(UUID.fromString("deca4829-f365-4781-9a72-4657c7608848"));
  }

  @Test
  void aMissingSlotCannotMoveMarkersToAnotherContainer() {
    var removed =
        corrections.saveAndFlush(
            P4kTestCorrections.curators(
                P4kKind.RESOURCE_TYPE, ORE_TUNGSTEN, "cargoContainers[0].slot", null, "null"));
    var kept =
        corrections.saveAndFlush(
            P4kTestCorrections.curators(
                P4kKind.RESOURCE_TYPE,
                ORE_TUNGSTEN,
                "cargoContainers[slot=oneSCU].entityClassGuid",
                null,
                "\"" + TUNGSTEN + "\""));

    runs.apply(liveCatalogue(), true);

    assertThat(stored(ORE_TUNGSTEN).getCargoContainers().get(2).entityClassGuid())
        .isEqualTo(TUNGSTEN);
    assertThat(corrections.findById(kept.getId()).orElseThrow().getPlacementPath())
        .isEqualTo("cargoContainers[2].entityClassGuid");
    assertThat(corrections.findById(removed.getId()).orElseThrow().getPlacementPath()).isNull();
  }

  @Test
  void anApply_attestsTheOriginsOfATypesOwnColumns() {
    runs.apply(liveCatalogue(), true);

    ResourceType ore = stored(ORE_TUNGSTEN);
    assertThat(ore.getP4kValueOrigins().originOf(P4kReportColumns.CLASS_NAME, ore.getClassName()))
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(
            ore.getP4kValueOrigins()
                .originOf(
                    P4kResourceTypeReconciler.VALIDATE_DEFAULT_CARGO_BOX,
                    ore.getValidateDefaultCargoBox()))
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void aSecondApply_matchesEveryType_andChangesNone() {
    runs.apply(liveCatalogue(), true);

    P4kImportResultDto second = runs.apply(liveCatalogue(), true);

    assertThat(second.resourceTypes()).isNotNull();
    assertThat(second.resourceTypes().matched()).isEqualTo(3);
    assertThat(second.resourceTypes().enriched()).isZero();
    assertThat(second.resourceTypes().created()).isZero();
  }

  @Test
  void aChangedCargoBoxCheck_isOneChangedType_whichThePreviewReportsAlike() {
    runs.apply(liveCatalogue(), true);
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode) oreTungstenRow(root).get(CARGO_BOX_CHECK)).put("value", false);
    byte[] catalogue = P4kTestCatalogues.bytes(root);

    List<P4kImportChange> previewed = runs.previewWithReport(catalogue).changes();
    assertThat(stored(ORE_TUNGSTEN).getValidateDefaultCargoBox()).isTrue();
    P4kImportResultDto result = runs.apply(catalogue, true);

    assertThat(result.resourceTypes()).isNotNull();
    assertThat(result.resourceTypes().enriched()).isEqualTo(1);
    List<P4kImportChange> applied = P4kImportRuns.report(changeRepository, result.runId());
    assertThat(P4kImportRuns.lines(applied, P4kKind.RESOURCE_TYPE))
        .containsExactly(
            "CHANGED "
                + ORE_TUNGSTEN_CLASS
                + " "
                + P4kResourceTypeReconciler.VALIDATE_DEFAULT_CARGO_BOX);
    P4kImportRuns.assertAlike(previewed, applied, P4kKind.RESOURCE_TYPE);
    assertThat(stored(ORE_TUNGSTEN).getValidateDefaultCargoBox()).isFalse();
  }

  @Test
  void aCompleteCatalogueWithoutAType_stampsItsRow() {
    runs.apply(liveCatalogue(), true);
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.remove(root, P4kReducedRecords.RESOURCE_TYPES, GUID, ORE_TUNGSTEN.toString());

    runs.apply(P4kTestCatalogues.bytes(root), true, true);

    assertThat(stored(ORE_TUNGSTEN).getP4kDeletedAt()).isNotNull();
    assertThat(stored(TUNGSTEN).getP4kDeletedAt()).isNull();
  }

  @Test
  void anEncryptedCargoBoxCheckOrContainer_isStoredWithTheEncryptedOrigin() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ObjectNode row = oreTungstenRow(root);
    ((ObjectNode) row.get(CARGO_BOX_CHECK)).put(ENCRYPTED_MARKER, true);
    ObjectNode oneScu = (ObjectNode) row.get(CONTAINERS).get("value").get(3);
    ((ObjectNode) oneScu.get("value").get("slot")).put(ENCRYPTED_MARKER, true);

    runs.apply(P4kTestCatalogues.bytes(root), true);

    ResourceType ore = stored(ORE_TUNGSTEN);
    assertThat(ore.getValidateDefaultCargoBox()).isTrue();
    assertThat(
            ore.getP4kValueOrigins()
                .originOf(
                    P4kResourceTypeReconciler.VALIDATE_DEFAULT_CARGO_BOX,
                    ore.getValidateDefaultCargoBox()))
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(ore.getCargoContainers().get(3).p4kValueOrigin())
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(ore.getCargoContainers().get(4).p4kValueOrigin())
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  /**
   * Reads the reduced LIVE fixture, whose resource-type dataset is complete.
   *
   * @return the plain catalogue JSON
   */
  private static byte[] liveCatalogue() {
    return P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE);
  }

  /**
   * Finds the row of the resource type {@code Ore_Tungsten}.
   *
   * @param root the envelope
   * @return the mutable row
   */
  private static ObjectNode oreTungstenRow(@NotNull ObjectNode root) {
    return P4kReducedRecords.row(
        root, P4kReducedRecords.RESOURCE_TYPES, GUID, ORE_TUNGSTEN.toString());
  }

  /**
   * Finds the stored resource type of a GUID.
   *
   * @param guid the P4K GUID
   * @return the type
   */
  private ResourceType stored(UUID guid) {
    return resourceTypeRepository.findAll().stream()
        .filter(row -> guid.equals(row.getP4kUuid()))
        .findFirst()
        .orElseThrow();
  }
}
