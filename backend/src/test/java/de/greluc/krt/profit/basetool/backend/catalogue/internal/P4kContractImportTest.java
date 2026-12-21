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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * The contracts, sub contracts and contract scenarios of the P4K catalogue are imported by their
 * own GUID with their lists (REQ-P4K-109), from the fixture's real rows: a contract with a sub
 * contract, one with blueprint rewards, reputation gains and a standing requirement, one with a
 * fixed reward, an unreleased one and one offered at a star.
 */
@SpringBootTest
@Transactional
class P4kContractImportTest {

  private static final UUID FOXWELL = UUID.fromString("501df9ce-0359-4492-80aa-cf5a746bbf9b");
  private static final UUID FOXWELL_SUB = UUID.fromString("8f5ed9e1-04e9-4f26-b127-90d909bee025");
  private static final UUID BATTAGLIA = UUID.fromString("b74ed677-1f03-4e8e-abed-8896d3bc0e2d");
  private static final UUID RACING = UUID.fromString("4b81da93-cc6b-04f2-4557-d5417582ad90");
  private static final UUID UNRELEASED = UUID.fromString("b993b59a-fc1e-406e-8bda-d1166afb8805");
  private static final UUID ROX = UUID.fromString("197edd18-dfd6-4ad4-b061-88cf56632e3c");
  private static final String CONTRACTS = "projections.contracts";
  private static final String GUID = "guid";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameContractRepository contractRepository;
  @Autowired private GameContractScenarioRepository scenarioRepository;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesEveryContract_aSubContractUnderItsOwnGuidBesideItsContract() {
    P4kImportResultDto result = runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(result.contracts()).isNotNull();
    assertThat(result.contracts().created()).isEqualTo(8);
    GameContract contract = stored(FOXWELL);
    GameContract sub = stored(FOXWELL_SUB);
    assertThat(contract.getSubContractGuid()).isNull();
    assertThat(sub.getContractGuid()).isEqualTo(FOXWELL);
    assertThat(sub.getSubContractGuid()).isEqualTo(FOXWELL_SUB);
    assertThat(sub.getDebugName()).isEqualTo(contract.getDebugName());
    assertThat(sub.getLocationPrerequisites())
        .containsExactly(
            new P4kContractDto.LocationPrerequisite(
                "InvisibleTimer_MissionLocation_BP",
                null,
                "handler",
                "LocalSystem",
                P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void anApply_storesAContractsTextsInEnglish_andItsListsInOrder() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    GameContract battaglia = stored(BATTAGLIA);
    assertThat(battaglia.getTitle()).isEqualTo("Blackbox Retrieval");
    assertThat(battaglia.getContractor()).isEqualTo("Recco Battaglia");
    assertThat(battaglia.getDescription()).startsWith("*********** People's Alliance");
    assertThat(battaglia.getCanBeShared()).isFalse();
    assertThat(battaglia.getCanBeSharedLayer()).isEqualTo("contract");
    assertThat(battaglia.getBlueprintRewards())
        .containsExactly(
            new GameContractBlueprintReward(
                UUID.fromString("a866fb96-3a32-4028-b8bf-aa1e4ca3cb09"),
                "result",
                1.0,
                P4kValueOrigin.ENCRYPTED));
    assertThat(battaglia.getReputationGains())
        .extracting(GameContractReputationGain::amount)
        .containsExactly(200L, 40L);
    assertThat(battaglia.getStandingRequirements())
        .singleElement()
        .satisfies(requirement -> {
          assertThat(requirement.exclude()).isFalse();
          assertThat(requirement.minStandingGuid())
              .isEqualTo(UUID.fromString("ed57ef3d-fc4c-4615-ad2f-1a5c8a5b3ead"));
          assertThat(requirement.p4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
        });
    assertThat(battaglia.getPickupPlaces()).hasSize(5);
    assertThat(battaglia.getPickupPlaces().getFirst())
        .isEqualTo(
            new GameContractPlace(
                UUID.fromString("17092f34-d9c8-4d50-89f6-a92940b9cd52"),
                "SolarSystem",
                "Nyx System",
                P4kValueOrigin.ENCRYPTED));
    assertThat(stored(RACING).getFixedRewards())
        .containsExactly(
            new GameContractFixedReward("UEC", 0L, 4500L, true, P4kValueOrigin.UNENCRYPTED));
  }

  @Test
  void anUnreleasedContract_isStoredWithItsReleaseFlags() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    GameContract unreleased = stored(UNRELEASED);
    assertThat(unreleased.getNotForRelease()).isTrue();
    assertThat(unreleased.getTitle()).isNull();
    assertThat(unreleased.getOfferPlaces())
        .extracting(GameContractPlace::objectType, GameContractPlace::name)
        .containsExactly(tuple("Star", "Pyro"));
    assertThat(stored(RACING).getHandlerNotForRelease()).isTrue();
  }

  @Test
  void anApply_attestsAMarkedColumn_andLeavesAnUnmarkedOneEncrypted() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    GameContract battaglia = stored(BATTAGLIA);
    assertThat(battaglia.getP4kValueOrigins().originOf("title", battaglia.getTitle()))
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(battaglia.getP4kValueOrigins().originOf("handler", battaglia.getHandler()))
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(
            battaglia.getP4kValueOrigins().originOf("generator_guid", battaglia.getGeneratorGuid()))
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void anApply_storesTheScenarioTiersFlattenedInOrder() {
    P4kImportResultDto result = runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(result.contractScenarios()).isNotNull();
    assertThat(result.contractScenarios().created()).isEqualTo(2);
    GameContractScenario rox =
        scenarioRepository.findAll().stream()
            .filter(row -> ROX.equals(row.getP4kUuid()))
            .findFirst()
            .orElseThrow();
    assertThat(rox.getClassName()).isEqualTo("RoX_ScenarioProgress");
    assertThat(rox.getTiers())
        .extracting(GameContractScenarioTier::tierIndex, GameContractScenarioTier::minPoints)
        .containsExactly(
            tuple(0, 18000L),
            tuple(1, 30000L),
            tuple(2, 60000L),
            tuple(3, 72000L),
            tuple(4, 102000L),
            tuple(5, 120000L));
    GameContractScenarioTier last = rox.getTiers().getLast();
    assertThat(last.factionReputationGuid())
        .isEqualTo(UUID.fromString("016c2950-0292-468c-a408-a5283b52f158"));
    assertThat(last.completionType()).isEqualTo("CompletionType_GlobalProgression");
    assertThat(last.blueprintPoolGuids())
        .containsExactly(
            UUID.fromString("f638ceff-38a2-442f-9233-389619957104"),
            UUID.fromString("4d724371-4658-4a22-828a-0b077b163e1a"),
            UUID.fromString("1bcdf005-1192-4b2f-b8c1-86e48e084f97"));
  }

  @Test
  void aSecondApply_matchesEveryContractAndScenario_andChangesNone() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    P4kImportResultDto second = runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(second.contracts()).isNotNull();
    assertThat(second.contracts().matched()).isEqualTo(8);
    assertThat(second.contracts().enriched()).isZero();
    assertThat(second.contracts().created()).isZero();
    assertThat(second.contractScenarios()).isNotNull();
    assertThat(second.contractScenarios().matched()).isEqualTo(2);
    assertThat(second.contractScenarios().enriched()).isZero();
  }

  @Test
  void aChangedTimeToComplete_isOneChangedContract_whichThePreviewReportsAlike() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode time =
        (ObjectNode) P4kReducedRecords.value(contractRow(root, BATTAGLIA).get("timeToComplete"));
    time.put("finite", 13.0);
    byte[] catalogue = P4kTestCatalogues.bytes(root);

    List<P4kImportChange> previewed = runs.previewWithReport(catalogue).changes();
    assertThat(stored(BATTAGLIA).getTimeToComplete()).isEqualTo(12.0);
    P4kImportResultDto result = runs.apply(catalogue, false);

    assertThat(result.contracts()).isNotNull();
    assertThat(result.contracts().enriched()).isEqualTo(1);
    List<String> applied =
        P4kImportRuns.lines(
            P4kImportRuns.report(changeRepository, result.runId()), P4kKind.CONTRACT);
    assertThat(applied).containsExactly("CHANGED Battaglia_RecoverItem_Intro time_to_complete");
    assertThat(P4kImportRuns.lines(previewed, P4kKind.CONTRACT)).containsExactlyElementsOf(applied);
    assertThat(stored(BATTAGLIA).getTimeToComplete()).isEqualTo(13.0);
  }

  @Test
  void aCompleteCatalogueWithoutAContract_stampsItsRow() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.remove(root, CONTRACTS, GUID, BATTAGLIA.toString());

    runs.apply(P4kTestCatalogues.bytes(root), false, true);

    assertThat(stored(BATTAGLIA).getP4kDeletedAt()).isNotNull();
    assertThat(stored(RACING).getP4kDeletedAt()).isNull();
  }

  /**
   * Finds the stored contract of a GUID.
   *
   * @param guid the contract's own P4K GUID
   * @return the contract
   */
  private GameContract stored(UUID guid) {
    return contractRepository.findAll().stream()
        .filter(row -> guid.equals(row.getP4kUuid()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Finds the row of a contract that is no sub contract.
   *
   * @param root the envelope
   * @param guid the contract's GUID
   * @return the row
   */
  private static ObjectNode contractRow(ObjectNode root, UUID guid) {
    return (ObjectNode)
        StreamSupport.stream(P4kReducedRecords.rows(root, CONTRACTS).spliterator(), false)
            .filter(
                row -> guid.toString().equals(P4kReducedRecords.value(row.get(GUID)).asString()))
            .findFirst()
            .orElseThrow();
  }
}
