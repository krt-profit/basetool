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
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogBlueprintRows;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogVariant;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintDto;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
  @Autowired private ExchangeCatalogBlueprintRows exchange;

  private P4kImportRuns runs;
  private Blueprint blueprint;
  private P4kBlueprintRecipe before;
  private List<P4kBlueprintRecipe.Return> returnsBefore;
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
    returnsBefore = P4kBlueprintRecipe.storedReturns(blueprint);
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
    String resource = casingResource();
    casing().set("resourceGuid", unreadable());
    P4kCorrection correction =
        correct(
            ROOT + ".options[0].options",
            0,
            "{\"kind\":\"resource\",\"resourceGuid\":%s,\"quantityScu\":%s}"
                .formatted(resource, SCU));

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

  @ParameterizedTest
  @ValueSource(strings = {"null", "\"Aurora\""})
  void aCorrectionThatLeavesALineWithoutItsResource_opensItsCaseAlone(@NotNull String value) {
    P4kCorrection broken = correct(CASING + ".resourceGuid", null, value);
    P4kCorrection correction = correct(LINER + ".quantityScu", null, "0.09");

    UUID runId = apply();

    assertThat(reasonsOf(broken)).containsExactly(P4kReviewReason.CORRECTION_TARGET_MISSING);
    assertStored(correction, runId);
    assertThat(quantities()).hasSize(2).contains(0.09);
  }

  @Test
  void aLineACorrectionStatesWithoutAKind_opensItsCase() {
    P4kCorrection correction =
        correct(
            ROOT + ".options[0].options",
            0,
            "{\"resourceGuid\":%s,\"quantityScu\":%s}".formatted(casingResource(), SCU));

    assertRefused(correction, apply());
  }

  @Test
  void aCostRowTheExportLacks_isSuppliedByACorrection_andStaysOutOfThePublicExchange() {
    String resource = casingResource();
    ObjectNode casing = P4kReducedRecords.cost(tier(), 0, 0);
    P4kReducedRecords.costs(tier()).removeIf(cost -> cost == casing);
    P4kCorrection correction =
        correct(
            ROOT + ".options[0].options",
            0,
            "{\"kind\":\"resource\",\"resourceGuid\":%s,\"quantityScu\":%s}"
                .formatted(resource, SCU));

    UUID runId = apply();

    assertStored(correction, runId);
    assertThat(quantities()).contains(SCU);
    assertThat(recipeOrigin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void aDanglingLink_isSuppliedByACorrection_andStaysOutOfThePublicExchange() {
    String resource = casingResource();
    ((ObjectNode) casing().get("resourceGuid"))
        .putObject("value")
        .put("status", "dangling")
        .putNull("guid");
    P4kCorrection correction = correct(CASING + ".resourceGuid", null, resource);

    UUID runId = apply();

    assertStored(correction, runId);
    assertThat(stored()).isEqualTo(before);
    assertThat(recipeOrigin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void aQuantityThatIsNoFiniteNumber_keepsTheRecipe_withoutItsAttestation() {
    assertThat(recipeOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    ((ObjectNode) casing().get("quantityScu"))
        .putObject("value")
        .put("type", "f32")
        .putNull("finite");

    apply();

    assertThat(stored()).isEqualTo(before);
    assertThat(recipeOrigin()).isNull();
  }

  @Test
  void aCellThatFeedsNoValueOfTheRecipe_holdsNothingBack() {
    P4kReducedRecords.context(P4kReducedRecords.cost(tier()))
        .set("compositionInclusion", unreadable());
    P4kCorrection correction = correct(LINER + ".quantityScu", null, "0.09");

    UUID runId = apply();

    assertStored(correction, runId);
    assertThat(quantities()).contains(0.09);
  }

  @Test
  void aCorrectionInATierWithoutAMandatoryCost_opensItsCase() {
    ((ArrayNode) P4kReducedRecords.value(tier().get("optional")))
        .add(P4kReducedRecords.costPosition(tier(), 1, 0));
    tier().set("mandatory", P4kCells.withState("absent"));
    P4kCorrection correction = correct("tiers[0].optional[0].quantityScu", null, "0.09");

    assertRefused(correction, apply());
    assertThat(returnsBefore).isNotEmpty();
    assertThat(P4kBlueprintRecipe.storedReturns(blueprint)).isEqualTo(returnsBefore);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", ",\"origin\":\"UNENCRYPTED\""})
  void aTierACorrectionReplaces_staysOutOfThePublicExchange_whateverOriginItStates(
      @NotNull String origin) {
    casing().set("quantityScu", unreadable());
    P4kCorrection correction = correct("tiers", 0, tierJson(origin));

    UUID runId = apply();

    assertStored(correction, runId);
    assertThat(quantities()).containsExactly(SCU);
    assertThat(recipeOrigin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void aReplacedTierWithAnotherCraftTime_whichNothingReads_opensItsCase() {
    P4kCorrection correction =
        correct(
            "tiers",
            0,
            tierJson(",\"craftTimeSeconds\":{\"value\":77,\"origin\":\"UNENCRYPTED\"}"));

    assertRefused(correction, apply());
  }

  @Test
  void aLineACorrectionReplacesInAReadableTier_staysOutOfThePublicExchange() {
    P4kCorrection correction =
        correct(ROOT + ".options[0].options", 0, lineJson("resource", String.valueOf(SCU)));

    UUID runId = apply();

    assertStored(correction, runId);
    assertThat(quantities()).contains(SCU);
    assertThat(recipeOrigin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void aQuantityTheExportLeavesOut_isSuppliedByACorrection_andStaysOutOfThePublicExchange() {
    casing().set("quantityScu", P4kCells.withState("absent"));
    P4kCorrection correction = correct(CASING + ".quantityScu", null, String.valueOf(SCU));

    UUID runId = apply();

    assertStored(correction, runId);
    assertThat(quantities()).contains(SCU);
    assertThat(recipeOrigin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void aCorrectedQuantityOfAReadableTier_keepsTheRecipesOrigin() {
    P4kCorrection correction = correct(CASING + ".quantityScu", null, String.valueOf(SCU));

    UUID runId = apply();

    assertStored(correction, runId);
    assertThat(recipeOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @ParameterizedTest
  @ValueSource(strings = {CASING + ".kind", ROOT + ".options[0].modifiers[0].ranges[0].kind"})
  void aKindTheImportDoesNotKnow_opensTheCorrectionsCase(@NotNull String path) {
    P4kCorrection correction = correct(path, null, "\"Resource\"");

    assertRefused(correction, apply());
  }

  @Test
  void aReplacedLineOfAKindTheImportDoesNotKnow_opensItsCase() {
    P4kCorrection correction =
        correct(ROOT + ".options[0].options", 0, lineJson("Resource", String.valueOf(SCU)));

    assertRefused(correction, apply());
  }

  @ParameterizedTest
  @ValueSource(strings = {"\"NaN\"", "\"Infinity\"", "1e400"})
  void aQuantityThatIsNotFinite_opensTheCorrectionsCase(@NotNull String value) {
    P4kCorrection correction = correct(CASING + ".quantityScu", null, value);

    assertRefused(correction, apply());
  }

  @Test
  void moreUnitsThanTheirColumnHolds_openTheCorrectionsCase() {
    P4kCorrection correction =
        correct(
            ROOT + ".options[0].options",
            0,
            "{\"kind\":\"item\",\"itemGuid\":%s,\"quantityUnits\":2000000000,\"quantityMultiplier\":2}"
                .formatted(casingResource()));

    assertRefused(correction, apply());
  }

  @Test
  void aNegativePlaceOfALine_opensTheCorrectionsCase() {
    P4kCorrection correction = correct(ROOT + ".options[0].position.tierIndex", null, "-1");

    assertRefused(correction, apply());
  }

  @Test
  void moreUnitsInTheExportThanTheirColumnHolds_keepTheRecipe() {
    casing().put("type", "item").put("quantityUnits", 2_000_000_000).putNull("minQuality");
    casing().set("itemGuid", casing().get("resourceGuid"));
    P4kReducedRecords.context(P4kReducedRecords.cost(tier(), 0, 0)).put("quantityMultiplier", 2);

    apply();

    assertThat(stored()).isEqualTo(before);
    assertThat(recipeOrigin()).isNull();
  }

  @Test
  void theRemovalOfTheOnlyTier_opensItsCase() {
    P4kCorrection correction = correct("tiers", 0, "null");

    assertRefused(correction, apply());
  }

  @Test
  void theRemovalOfTheFirstTier_isJudgedOnTheOneThatBecomesTheFirst() {
    secondTier();
    P4kCorrection correction = correct("tiers", 0, "null");

    UUID runId = apply();

    assertStored(correction, runId);
    assertThat(quantities()).containsExactly(SCU, 0.02);
  }

  @Test
  void aCorrectedCostMarksTheRecipeWhenItsTierBecomesFirst() {
    secondTier();
    String path = "tiers[1].mandatory.options[0].options[0].quantityScu";
    correct(path, null, "0.09");
    correct("tiers", 0, "null");

    apply();

    assertThat(quantities()).containsExactly(0.09, 0.02);
    var row =
        exchange.rows(ExchangeCatalogVariant.MEMBER).stream()
            .map(ExchangeCatalogBlueprintDto.class::cast)
            .filter(recipe -> ARMS.equals(recipe.guid()))
            .findFirst()
            .orElseThrow();
    assertThat(row.recipe()).isNotNull();
    assertThat(row.corrections())
        .singleElement()
        .satisfies(marker -> {
          assertThat(marker.exportPath()).isEqualTo(path);
          assertThat(marker.pointer()).isEqualTo("/recipe");
          assertThat(marker.raw().asDouble()).isEqualTo(SCU);
        });
  }

  @Test
  void theRemovalOfTheFirstTier_opensItsCase_whenTheNextOneIsUnread() {
    P4kReducedRecords.meaning(costOfSecondTier(secondTier())).set("quantityScu", unreadable());
    P4kCorrection correction = correct("tiers", 0, "null");

    assertRefused(correction, apply());
  }

  @Test
  void theCraftTimeInsideATier_whichNothingReads_opensItsCase() {
    P4kCorrection correction = correct("tiers[0].craftTimeSeconds", null, "77");

    assertRefused(correction, apply());
    assertThat(blueprint.getCraftTimeSeconds()).isEqualTo(120);
  }

  @ParameterizedTest
  @ValueSource(strings = {CASING, LINER})
  void aCorrectedAndARefusedRecipe_reportAlikeInThePreview_andChangeNothingInASecondApply(
      @NotNull String line) {
    casing().set("quantityScu", unreadable());
    correct(line + ".quantityScu", null, String.valueOf(SCU));
    final List<P4kImportChange> preview =
        runs.previewWithReport(P4kTestCatalogues.bytes(root)).changes();

    final List<P4kImportChange> first = P4kImportRuns.report(changeRepository, apply(true));
    final P4kValueOrigins origins = blueprint.getP4kValueOrigins();
    final P4kBlueprintRecipe stored = stored();
    final List<P4kImportChange> second = P4kImportRuns.report(changeRepository, apply(true));

    P4kImportRuns.assertAlike(ofArms(preview), ofArms(first), P4kKind.BLUEPRINT);
    assertThat(ofArms(second))
        .isNotEmpty()
        .extracting(P4kImportChange::getChangeType)
        .doesNotContain(P4kChangeType.CHANGED);
    assertThat(stored()).isEqualTo(stored);
    assertThat(blueprint.getP4kValueOrigins()).isEqualTo(origins);
  }

  @Test
  void theCraftTimeOfABlueprintWithAnUnreadableCost_isCorrectedOnItsOwn() {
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
  private static List<P4kImportChange> ofArms(@NotNull List<P4kImportChange> changes) {
    return changes.stream().filter(change -> ARMS.equals(change.getGuid())).toList();
  }

  @NotNull
  private UUID apply() {
    return apply(false);
  }

  @NotNull
  private UUID apply(boolean createItemsAndShips) {
    return Objects.requireNonNull(
        runs.apply(P4kTestCatalogues.bytes(root), createItemsAndShips).runId());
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
   * Returns the GUID of the casing's resource.
   *
   * @return the GUID as a JSON string
   */
  @NotNull
  private String casingResource() {
    return P4kReducedRecords.value(casing().get("resourceGuid")).toString();
  }

  @Nullable
  private P4kValueOrigin recipeOrigin() {
    return blueprint
        .getP4kValueOrigins()
        .originOf(P4kBlueprintValues.RECIPE, P4kRecipeOriginValues.of(stored()));
  }

  /**
   * Adds a copy of the first tier as the second one, its casing with another quantity.
   *
   * @return the second tier's row
   */
  @NotNull
  private ObjectNode secondTier() {
    ObjectNode copy = tier().deepCopy();
    P4kReducedRecords.meaning(P4kReducedRecords.cost(copy, 0, 0))
        .set("quantityScu", copy.numberNode(SCU));
    copy.findParents("tierIndex").forEach(holder -> ((ObjectNode) holder).put("tierIndex", 1));
    P4kReducedRecords.rows(root, P4kReducedRecords.BLUEPRINT_TIERS).add(copy);
    return copy;
  }

  /**
   * Finds the resource line of the second tier's casing.
   *
   * @param tier the second tier's row
   * @return the cost
   */
  @NotNull
  private static ObjectNode costOfSecondTier(@NotNull ObjectNode tier) {
    ObjectNode position = P4kReducedRecords.costPosition(tier, 0, 0).put("tierIndex", 1);
    return P4kReducedRecords.costs(tier)
        .valueStream()
        .filter(cost -> position.equals(P4kReducedRecords.value(cost.get("position"))))
        .map(ObjectNode.class::cast)
        .findFirst()
        .orElseThrow();
  }

  /**
   * Builds a tier with the casing as its only slot.
   *
   * @param more further fields of the tier, each with a leading comma
   * @return the tier as JSON
   */
  @NotNull
  private String tierJson(@NotNull String more) {
    return ("{\"mandatory\":{\"kind\":\"select\",\"count\":1,\"options\":[{\"kind\":\"select\","
            + "\"slot\":\"CASING\",\"count\":1,\"options\":[%s]}]}%s}")
        .formatted(lineJson("resource", String.valueOf(SCU)), more);
  }

  @NotNull
  private String lineJson(@NotNull String kind, @NotNull String quantity) {
    return "{\"kind\":\"%s\",\"resourceGuid\":%s,\"quantityScu\":%s}"
        .formatted(kind, casingResource(), quantity);
  }
}
