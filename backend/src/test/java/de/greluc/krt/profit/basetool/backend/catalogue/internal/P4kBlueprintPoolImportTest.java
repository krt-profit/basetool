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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The blueprint pools of the P4K catalogue are imported by GUID with their slots, their total
 * weight and the contracts that draw from them (REQ-P4K-106), from the fixture's real rows: a pool
 * with a slot that names no blueprint, one that names a blueprint twice, and one with a single
 * slot.
 */
@SpringBootTest
@Transactional
class P4kBlueprintPoolImportTest {

  private static final UUID ASD = UUID.fromString("a79a915d-5186-4f87-8140-69bca9fc335e");
  private static final UUID VAUGHN = UUID.fromString("6876ee7a-114b-4414-9af1-bfdcdd303204");
  private static final UUID LEGS = UUID.fromString("00495d07-54cb-4d92-a987-a4da725e75b9");
  private static final UUID REPEATED = UUID.fromString("4885f099-b226-4a44-8cb6-03c3c176749c");
  private static final UUID VAUGHN_GENERATOR =
      UUID.fromString("4fe175e2-d47a-4d26-9b44-634511a2fe29");
  private static final String VAUGHN_CLASS = "BP_MISSIONREWARD_VaughnGenerator_EliminateBoss";
  private static final String POOLS = "definitions.blueprintPools";
  private static final String WEIGHTS = "projections.blueprintPoolWeights";
  private static final String GUID = "guid";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private BlueprintPoolRepository poolRepository;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesEverySlotInOrder_keepingASlotWithoutBlueprintAndARepeatedBlueprint() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    BlueprintPool asd = stored(ASD);
    assertThat(asd.getClassName()).isEqualTo("BP_MISSIONREWARD_ASD2C");
    assertThat(asd.getTotalWeight()).isEqualTo(16.0);
    assertThat(asd.getSlots()).hasSize(16);
    assertThat(asd.getSlots().get(13))
        .as("a slot that names no blueprint keeps its place and weight")
        .isEqualTo(new BlueprintPoolSlot(null, 1.0, P4kValueOrigin.UNENCRYPTED));
    assertThat(asd.getSlots().getFirst())
        .isEqualTo(
            new BlueprintPoolSlot(
                UUID.fromString("55f51eb4-b71e-4048-8dcf-039bc5034be5"),
                1.0,
                P4kValueOrigin.UNENCRYPTED));

    BlueprintPool vaughn = stored(VAUGHN);
    assertThat(vaughn.getTotalWeight()).isEqualTo(11.0);
    assertThat(vaughn.getSlots()).hasSize(11);
    assertThat(vaughn.getSlots().subList(7, 9))
        .extracting(BlueprintPoolSlot::blueprintGuid)
        .containsExactly(REPEATED, REPEATED);
    assertThat(stored(LEGS).getSlots()).hasSize(1);
  }

  @Test
  void anApply_storesTheContractsThatDrawFromAPool_withTheirTitlesInEnglish() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(stored(VAUGHN).getRewardSources())
        .containsExactly(
            new BlueprintPoolRewardSource(
                VAUGHN_GENERATOR,
                "libs/foundry/records/contracts/contractgenerator/thecouncil_guild/vaughn/"
                    + "vaughn_generator",
                UUID.fromString("49e03834-2e9c-bebb-87cd-3840679d4a96"),
                "They Will Be Missed",
                null,
                1.0,
                P4kValueOrigin.UNENCRYPTED),
            new BlueprintPoolRewardSource(
                VAUGHN_GENERATOR,
                "libs/foundry/records/contracts/contractgenerator/thecouncil_guild/vaughn/"
                    + "vaughn_generator",
                UUID.fromString("46590930-4039-d4e2-5f80-8059137a3bb8"),
                "All Things Come To An End",
                null,
                1.0,
                P4kValueOrigin.UNENCRYPTED));
    assertThat(stored(ASD).getRewardSources())
        .extracting(BlueprintPoolRewardSource::title)
        .containsExactly("Jorrit Dossier: Updated Seismic Data");
  }

  @Test
  void anApply_attestsTheOriginsOfAPoolsOwnColumns() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    BlueprintPool legs = stored(LEGS);
    assertThat(legs.getP4kValueOrigins().originOf(P4kReportColumns.CLASS_NAME, legs.getClassName()))
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(
            legs.getP4kValueOrigins()
                .originOf(P4kBlueprintPoolReconciler.TOTAL_WEIGHT, legs.getTotalWeight()))
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void aSecondApply_matchesEveryPool_andChangesNone() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    P4kImportResultDto second = runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(second.blueprintPools()).isNotNull();
    assertThat(second.blueprintPools().matched()).isEqualTo(3);
    assertThat(second.blueprintPools().enriched()).isZero();
    assertThat(second.blueprintPools().created()).isZero();
  }

  @Test
  void aChangedTotalWeight_isOneChangedPool_whichThePreviewReportsAlike() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode total =
        (ObjectNode) P4kReducedRecords.value(weightRow(root, VAUGHN).get("totalWeight"));
    total.put("finite", 12.0);
    byte[] catalogue = P4kTestCatalogues.bytes(root);

    List<P4kImportChange> previewed = runs.previewWithReport(catalogue).changes();
    assertThat(stored(VAUGHN).getTotalWeight()).isEqualTo(11.0);
    P4kImportResultDto result = runs.apply(catalogue, false);

    assertThat(result.blueprintPools()).isNotNull();
    assertThat(result.blueprintPools().enriched()).isEqualTo(1);
    List<String> applied =
        P4kImportRuns.lines(
            P4kImportRuns.report(changeRepository, result.runId()), P4kKind.BLUEPRINT_POOL);
    assertThat(applied).containsExactly("CHANGED " + VAUGHN_CLASS + " total_weight");
    assertThat(P4kImportRuns.lines(previewed, P4kKind.BLUEPRINT_POOL))
        .containsExactlyElementsOf(applied);
    assertThat(stored(VAUGHN).getTotalWeight()).isEqualTo(12.0);
  }

  @Test
  void aCompleteCatalogueWithoutAPool_stampsItsRow() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.remove(root, POOLS, GUID, LEGS.toString());

    runs.apply(P4kTestCatalogues.bytes(root), false, true);

    assertThat(stored(LEGS).getP4kDeletedAt()).isNotNull();
    assertThat(stored(ASD).getP4kDeletedAt()).isNull();
  }

  /**
   * Finds the stored pool of a GUID.
   *
   * @param guid the P4K GUID
   * @return the pool
   */
  private BlueprintPool stored(UUID guid) {
    return poolRepository.findAll().stream()
        .filter(row -> guid.equals(row.getP4kUuid()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Finds the weight row of a pool, which names the pool by a {@code {recordIndex, guid}} object.
   *
   * @param root the envelope
   * @param pool the pool's GUID
   * @return the row
   */
  private static ObjectNode weightRow(ObjectNode root, UUID pool) {
    return (ObjectNode)
        StreamSupport.stream(P4kReducedRecords.rows(root, WEIGHTS).spliterator(), false)
            .filter(row -> pool.toString().equals(guidOf(row.get("pool"))))
            .findFirst()
            .orElseThrow();
  }

  /**
   * Reads the GUID a pool reference names.
   *
   * @param reference the reference
   * @return the GUID text, or {@code null}
   */
  private static String guidOf(JsonNode reference) {
    JsonNode guid = P4kReducedRecords.value(reference).get(GUID);
    JsonNode value = P4kReducedRecords.value(guid);
    return value == null ? null : value.asString();
  }
}
