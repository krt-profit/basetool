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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A correction in the cost tree of a blueprint is judged on the corrected tier: it is stored once
 * no cost of the tier stays unread, else its case opens and the recipe stays (REQ-P4K-003,
 * REQ-P4K-092).
 */
@SpringBootTest
@Transactional
class P4kCorrectedRecipeImportTest {

  /** The fixture's light arms blueprint: two slots with one resource line each. */
  private static final UUID ARMS = UUID.fromString("0037f308-adfc-4c4e-994f-cd477e895aab");

  private static final String ARMS_KEY = "BP_CRAFT_vgl_armor_light_arms_01_01_20";
  private static final String UNREADABLE = "unreadable";
  private static final String ROOT = "tiers[0].mandatory";
  private static final String CASING = ROOT + ".options[0].options[0]";
  private static final String LINER = ROOT + ".options[1].options[0]";
  private static final double SCU = 0.07;

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private BlueprintRepository blueprintRepository;

  private P4kImportRuns runs;
  private Blueprint blueprint;
  private P4kBlueprintRecipe before;
  private ObjectNode root;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
    blueprint = new Blueprint();
    blueprint.setScwikiUuid(UUID.randomUUID());
    blueprint.setScwikiKey(ARMS_KEY);
    blueprintRepository.save(blueprint);
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    before = Objects.requireNonNull(P4kBlueprintRecipe.stored(blueprint));
    root = P4kTestCatalogues.tree();
  }

  @Test
  void theCorrectionOfTheOnlyUnreadableCell_isStored() {
    casing().set("quantityScu", unreadable());
    P4kCorrection correction = correct(CASING + ".quantityScu", null, String.valueOf(SCU));

    UUID runId = apply();

    assertStored(correction, runId);
    assertThat(quantities()).contains(SCU);
    assertThat(P4kBlueprintRecipe.storedReturns(blueprint))
        .extracting(P4kBlueprintRecipe.Return::quantityScu)
        .contains(SCU / 2);
  }

  @Test
  void theCorrectionOfOneOfTwoUnreadableCells_opensItsCase_andTheRecipeStays() {
    casing().set("quantityScu", unreadable());
    liner().set("quantityScu", unreadable());
    P4kCorrection correction = correct(CASING + ".quantityScu", null, String.valueOf(SCU));

    assertRefused(correction, apply());
  }

  @Test
  void theCorrectionsOfBothUnreadableCells_areStoredTogether() {
    casing().set("quantityScu", unreadable());
    liner().set("quantityScu", unreadable());
    P4kCorrection casing = correct(CASING + ".quantityScu", null, String.valueOf(SCU));
    P4kCorrection liner = correct(LINER + ".quantityScu", null, "0.09");

    UUID runId = apply();

    assertStored(casing, runId);
    assertStored(liner, runId);
    assertThat(quantities()).containsExactly(SCU, 0.09);
  }

  @Test
  void aCorrectionBesideAnUnreadableCell_opensItsCase_andTheRecipeStays() {
    casing().set("quantityScu", unreadable());
    P4kCorrection correction = correct(LINER + ".quantityScu", null, "0.09");

    assertRefused(correction, apply());
  }

  @Test
  void aCorrectionThatReplacesTheLineWithTheUnreadableCell_isStored() {
    String resource = P4kReducedRecords.value(casing().get("resourceGuid")).toString();
    casing().set("resourceGuid", unreadable());
    P4kCorrection correction =
        correct(
            ROOT + ".options[0].options",
            0,
            "{\"kind\":\"resource\",\"resourceGuid\":%s,\"quantityScu\":%s}"
                .formatted(guid(resource), SCU));

    UUID runId = apply();

    assertStored(correction, runId);
    assertThat(reload(correction).getLastSeenRawValue()).doesNotContain("unread");
    assertThat(quantities()).contains(SCU);
  }

  @Test
  void aCorrectionThatRemovesTheOptionWithoutACost_isStored() {
    ObjectNode casing = P4kReducedRecords.cost(tier(), 0, 0);
    P4kReducedRecords.costs(tier()).removeIf(cost -> cost == casing);
    P4kCorrection correction = correct(ROOT + ".options[0].options", 0, "null");

    UUID runId = apply();

    assertStored(correction, runId);
    assertThat(quantities()).hasSize(1);
  }

  @Test
  void aCorrectionOfAnUnreadableModifierValue_isStored() {
    ObjectNode context = P4kReducedRecords.context(P4kReducedRecords.cost(tier(), 0));
    JsonNode modifier =
        P4kReducedRecords.value(P4kReducedRecords.value(context.get("modifiers")).get(0));
    ArrayNode ranges = (ArrayNode) P4kReducedRecords.value(modifier.get("ranges"));
    ((ObjectNode) P4kReducedRecords.value(ranges.get(0))).set("atEnd", unreadable());
    P4kCorrection correction =
        correct(ROOT + ".options[0].modifiers[0].ranges[0].atEnd", null, "1.4");

    UUID runId = apply();

    assertStored(correction, runId);
    assertThat(stored().groups().getFirst().modifiers())
        .extracting(P4kBlueprintRecipe.Modifier::atMax)
        .contains(1.4);
  }

  @Test
  void aCorrectionThatLeavesALineWithoutItsResource_opensItsCaseAlone() {
    P4kCorrection broken = correct(CASING + ".resourceGuid", null, "null");
    P4kCorrection correction = correct(LINER + ".quantityScu", null, "0.09");

    UUID runId = apply();

    assertThat(reasonsOf(broken)).containsExactly(P4kReviewReason.CORRECTION_TARGET_MISSING);
    assertStored(correction, runId);
    assertThat(quantities()).hasSize(2).contains(0.09);
  }

  @Test
  void theCraftTimeOfATierWithAnUnreadableCost_isCorrectedOnItsOwn() {
    casing().set("quantityScu", unreadable());
    P4kCorrection correction = correct("craftTimeSeconds", null, "77");

    UUID runId = apply();

    assertStored(correction, runId);
    assertThat(blueprint.getCraftTimeSeconds()).isEqualTo(77);
    assertThat(stored()).isEqualTo(before);
  }

  private void assertStored(@NotNull P4kCorrection correction, @NotNull UUID runId) {
    assertThat(reasonsOf(correction)).isEmpty();
    assertThat(reload(correction).getLastAppliedRunId()).isEqualTo(runId);
  }

  private void assertRefused(@NotNull P4kCorrection correction, @NotNull UUID runId) {
    assertThat(stored()).isEqualTo(before);
    assertThat(reasonsOf(correction)).containsExactly(P4kReviewReason.CORRECTION_TARGET_MISSING);
    assertThat(reload(correction).getLastAppliedRunId()).isNull();
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .extracting(P4kImportChange::getChangeType)
        .doesNotContain(P4kChangeType.CORRECTED);
  }

  @NotNull
  private UUID apply() {
    return Objects.requireNonNull(runs.apply(P4kTestCatalogues.bytes(root), false).runId());
  }

  @NotNull
  private P4kCorrection correct(
      @NotNull String path, @Nullable Integer index, @NotNull String value) {
    return correctionRepository.saveAndFlush(
        P4kTestCorrections.curators(P4kKind.BLUEPRINT, ARMS, path, index, value));
  }

  @NotNull
  private P4kCorrection reload(@NotNull P4kCorrection correction) {
    return correctionRepository.findById(correction.getId()).orElseThrow();
  }

  @NotNull
  private List<P4kReviewReason> reasonsOf(@NotNull P4kCorrection correction) {
    return caseRepository.findByReasonIn(P4kReviewReason.CORRECTION_REASONS).stream()
        .filter(reviewCase -> correction.getId().equals(reviewCase.getCorrectionId()))
        .map(P4kReviewCase::getReason)
        .toList();
  }

  @NotNull
  private P4kBlueprintRecipe stored() {
    return Objects.requireNonNull(P4kBlueprintRecipe.stored(blueprint));
  }

  @NotNull
  private List<Double> quantities() {
    return stored().groups().stream()
        .flatMap(group -> group.lines().stream())
        .map(P4kBlueprintRecipe.Line::quantityScu)
        .toList();
  }

  @NotNull
  private ObjectNode tier() {
    return P4kReducedRecords.blueprintTiers(root, ARMS).getFirst();
  }

  @NotNull
  private ObjectNode casing() {
    return P4kReducedRecords.meaning(P4kReducedRecords.cost(tier(), 0, 0));
  }

  @NotNull
  private ObjectNode liner() {
    return P4kReducedRecords.meaning(P4kReducedRecords.cost(tier(), 1, 0));
  }

  @NotNull
  private static ObjectNode unreadable() {
    return P4kCells.withState(UNREADABLE);
  }

  /**
   * Finds the GUID in the text of a link.
   *
   * @param link the link as JSON
   * @return the GUID as a JSON string
   */
  @NotNull
  private static String guid(@NotNull String link) {
    return Pattern.compile("\"[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\"")
        .matcher(link)
        .results()
        .findFirst()
        .orElseThrow()
        .group();
  }
}
