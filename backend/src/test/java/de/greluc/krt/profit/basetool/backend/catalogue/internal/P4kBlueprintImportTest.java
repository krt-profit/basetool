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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIngredient;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintModifierValueKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementModifier;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The P4K leads a blueprint's recipe, category, craft time and dismantle, and its blueprint
 * categories are the categories (REQ-P4K-027, ADR-0340); an admin's material for a resource that
 * joins no commodity survives the next APPLY (REQ-P4K-024).
 */
@SpringBootTest
@Transactional
class P4kBlueprintImportTest {

  /** The fixture's light-armour blueprint: CASING (unknown resource) and INSULATIVE LINER. */
  private static final UUID ARMS = UUID.fromString("0037f308-adfc-4c4e-994f-cd477e895aab");

  private static final String ARMS_KEY = "BP_CRAFT_vgl_armor_light_arms_01_01_20";

  /** The field of the crafting globals with the materials no dismantle returns. */
  private static final String EXCLUDED = "dismantleBlacklistResources";

  /** The {@code ResourceType} of the CASING line, which no commodity record carries. */
  private static final UUID CASING_RESOURCE =
      UUID.fromString("7f4599b0-a2b2-4178-8c7e-13292054ab20");

  /** The class name of the LIVE stealth light-legs blueprint, whose cost chooses two of three. */
  private static final String LEGS_KEY = "BP_CRAFT_thp_light_legs_01_01_01";

  /** The legs blueprint's rows of the reduced LIVE export, by dataset path. */
  private static final String LEGS_ROWS = "/p4k/blueprint-choose-2-of-3-live-reduced.json";

  private static final UUID ADMIN = UUID.fromString("00000000-0000-0000-0000-00000000a4d1");

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private BlueprintRepository blueprintRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private MaterialRepository materialRepository;
  @Autowired private P4kReviewCaseRepository reviewCaseRepository;
  @Autowired private P4kReviewService reviewService;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  private Blueprint wikiBlueprint() {
    Blueprint blueprint = new Blueprint();
    blueprint.setScwikiUuid(UUID.randomUUID());
    blueprint.setScwikiKey(ARMS_KEY);
    blueprint.setCraftTimeSeconds(999);
    return blueprintRepository.save(blueprint);
  }

  private Material material(String name) {
    Material material = new Material();
    material.setName(name);
    material.setType(MaterialType.RAW);
    return materialRepository.save(material);
  }

  /**
   * Finds the first tier of the light-armour blueprint.
   *
   * @param tree the catalogue
   * @return its {@code configurations.blueprintTiers} row
   */
  private static ObjectNode tier(ObjectNode tree) {
    return P4kReducedRecords.blueprintTiers(tree, ARMS).getFirst();
  }

  /**
   * Appends a copy of a cost under another position of its tier.
   *
   * @param tier the tier row
   * @param cost the cost to copy
   * @param options the copy's option index at each level below the root
   * @return the copy
   */
  private static ObjectNode copyCost(ObjectNode tier, ObjectNode cost, int... options) {
    ObjectNode copy = cost.deepCopy();
    copy.set("position", P4kReducedRecords.costPosition(tier, options));
    P4kReducedRecords.costs(tier).add(copy);
    return copy;
  }

  /**
   * Names the slot of a selection cost.
   *
   * @param cost the selection
   * @param slot its debug name, e.g. {@code CASING}
   */
  private static void slot(ObjectNode cost, String slot) {
    P4kReducedRecords.meaning(cost)
        .putObject("debugName")
        .put("type", "gameText")
        .put("sourceText", slot);
  }

  /**
   * Lists one more option of a selection cost.
   *
   * @param tier the selection's tier row
   * @param select the selection
   * @param options the option's index at each level below the root
   */
  private static void addOption(ObjectNode tier, ObjectNode select, int... options) {
    ((ArrayNode) P4kReducedRecords.value(P4kReducedRecords.meaning(select).get("options")))
        .add(P4kReducedRecords.costPosition(tier, options));
  }

  private static ObjectNode casingLine(ObjectNode tree) {
    return P4kReducedRecords.cost(tier(tree), 0, 0);
  }

  private static BlueprintIngredient line(Blueprint blueprint, UUID resource) {
    return blueprint.getIngredients().stream()
        .filter(i -> resource.equals(i.getP4kResourceGuid()))
        .findFirst()
        .orElseThrow();
  }

  @Test
  void aLineWithTwoScuAndAMultiplierOf1Point15_stores2Point3Scu() {
    ObjectNode tree = P4kTestCatalogues.tree();
    ObjectNode casing = casingLine(tree);
    P4kReducedRecords.meaning(casing).put("quantityScu", 2);
    P4kReducedRecords.context(casing).put("quantityMultiplier", 1.15);
    Blueprint blueprint = wikiBlueprint();

    runs.apply(P4kTestCatalogues.bytes(tree), false);

    assertThat(line(blueprint, CASING_RESOURCE).getQuantityScu()).isEqualTo(2.3);
  }

  @Test
  void aChoose2Of3Selection_isStoredAsOneSelectionWithThreeOptions() {
    ObjectNode tree = P4kTestCatalogues.tree();
    ObjectNode tier = tier(tree);
    slot(copyCost(tier, P4kReducedRecords.cost(tier, 0), 2), "PANEL COVERING");
    addOption(tier, P4kReducedRecords.cost(tier), 2);
    Blueprint blueprint = wikiBlueprint();

    runs.apply(P4kTestCatalogues.bytes(tree), false);

    assertThat(blueprint.getRequiredGroupCount()).isEqualTo(2);
    assertThat(blueprint.getRequirementGroups())
        .extracting(BlueprintRequirementGroup::getGroupKey)
        .containsExactly("CASING", "INSULATIVE LINER", "PANEL COVERING");
  }

  /**
   * Gives the root selection the casing slot's modifier as its own.
   *
   * @param tree the catalogue
   * @return the root's modifier
   */
  private static ObjectNode withRootModifier(ObjectNode tree) {
    ObjectNode tier = tier(tree);
    JsonNode casingModifiers =
        P4kReducedRecords.value(
            P4kReducedRecords.context(P4kReducedRecords.cost(tier, 0)).get("modifiers"));
    ObjectNode modifier = (ObjectNode) casingModifiers.get(0).deepCopy();
    P4kReducedRecords.context(P4kReducedRecords.cost(tier)).putArray("modifiers").add(modifier);
    return modifier;
  }

  @Test
  void aSelectRootsOwnModifiers_areStoredAsRecipeWideModifiers() {
    ObjectNode tree = P4kTestCatalogues.tree();
    withRootModifier(tree);
    Blueprint blueprint = wikiBlueprint();

    runs.apply(P4kTestCatalogues.bytes(tree), false);
    blueprintRepository.flush();

    assertThat(blueprint.getRecipeModifiers()).hasSize(1);
    BlueprintRequirementModifier recipeWide = blueprint.getRecipeModifiers().getFirst();
    assertThat(recipeWide.getBlueprint()).isSameAs(blueprint);
    assertThat(recipeWide.getRequirementGroup()).isNull();
    assertThat(recipeWide.getPropertyKey()).isEqualTo("armor_damagemitigation");
    assertThat(recipeWide.getValueKind()).isEqualTo(BlueprintModifierValueKind.MULTIPLIER);
    assertThat(recipeWide.getModifierAtMinQuality()).isEqualTo(0.85);
    assertThat(recipeWide.getModifierAtMaxQuality()).isEqualTo(1.15);
    assertThat(blueprint.getRequirementGroups())
        .extracting(g -> g.getModifiers().size())
        .containsExactly(1, 2);
  }

  @Test
  void anUnchangedRecipeWideModifier_isNeitherReportedNorRewritten() {
    ObjectNode tree = P4kTestCatalogues.tree();
    withRootModifier(tree);
    Blueprint blueprint = wikiBlueprint();
    runs.apply(P4kTestCatalogues.bytes(tree), false);
    BlueprintRequirementModifier first = blueprint.getRecipeModifiers().getFirst();
    BlueprintIngredient firstLine = blueprint.getIngredients().getFirst();

    runs.apply(P4kTestCatalogues.bytes(tree), false);

    assertThat(blueprint.getRecipeModifiers()).containsExactly(first);
    assertThat(blueprint.getIngredients().getFirst()).isSameAs(firstLine);
  }

  @Test
  void aChangedRecipeWideModifier_rewritesTheRecipeAndKeepsTheFilledDirection() {
    ObjectNode tree = P4kTestCatalogues.tree();
    ObjectNode modifier = withRootModifier(tree);
    Blueprint blueprint = wikiBlueprint();
    runs.apply(P4kTestCatalogues.bytes(tree), false);
    blueprint.getRecipeModifiers().getFirst().setBetterWhen("higher");

    ((ObjectNode) modifier.get("ranges").get(0)).put("atEnd", 1.3);
    runs.apply(P4kTestCatalogues.bytes(tree), false);

    assertThat(blueprint.getRecipeModifiers())
        .extracting(
            BlueprintRequirementModifier::getModifierAtMaxQuality,
            BlueprintRequirementModifier::getBetterWhen)
        .containsExactly(org.assertj.core.groups.Tuple.tuple(1.3, "higher"));
  }

  @Test
  void aRootWithoutModifiers_storesNoRecipeWideModifier() {
    Blueprint blueprint = wikiBlueprint();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(blueprint.getRecipeModifiers()).isEmpty();
  }

  @Test
  void theP4kLeadsTheRecipeCategoryCraftTimeAndDismantle() {
    Material aslarite = material("Aslarite");
    Blueprint blueprint = wikiBlueprint();

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(blueprint.getP4kUuid()).isEqualTo(ARMS);
    assertThat(blueprint.isP4kRecipe()).isTrue();
    assertThat(blueprint.getCraftTimeSeconds()).isEqualTo(120);
    assertThat(blueprint.getP4kCraftTimeSeconds()).isEqualTo(120);
    assertThat(blueprint.getCategory()).isNotNull();
    assertThat(blueprint.getCategory().getClassName()).isEqualTo("FPSArmours");
    assertThat(blueprint.getCategory().getName()).isNull();
    assertThat(blueprint.getRequiredGroupCount()).isNull();
    assertThat(blueprint.getDismantleEfficiency()).isEqualTo(0.5);
    assertThat(blueprint.getDismantleTimeSeconds()).isEqualTo(15);
    assertThat(line(blueprint, P4kTestCatalogues.ASLARITE).getMaterial()).isEqualTo(aslarite);
    assertThat(blueprint.getDismantleReturns())
        .extracting(r -> r.getP4kResourceGuid(), r -> r.getQuantityScu())
        .containsExactly(tuple(CASING_RESOURCE, 0.015), tuple(P4kTestCatalogues.ASLARITE, 0.01));
    BlueprintRequirementModifier casing =
        blueprint.getRequirementGroups().getFirst().getModifiers().getFirst();
    assertThat(casing.getPropertyKey()).isEqualTo("armor_damagemitigation");
    assertThat(casing.getLabel()).isEqualTo("Damage Mitigation");
    assertThat(casing.getValueKind()).isEqualTo(BlueprintModifierValueKind.MULTIPLIER);
    assertThat(casing.getModifierAtMinQuality()).isEqualTo(0.85);
    assertThat(casing.getModifierAtMaxQuality()).isEqualTo(1.15);
    assertThat(result.blueprintCategories()).isNotNull();
    assertThat(result.blueprintCategories().created()).isEqualTo(2);
  }

  @ParameterizedTest
  @ValueSource(strings = {"null", "absent"})
  void aListOfExcludedMaterialsThatStatesNone_bringsBackEveryReturn(String form) {
    Material aslarite = material("Aslarite");
    Blueprint blueprint = wikiBlueprint();
    runs.apply(P4kTestCatalogues.bytes(excluding(P4kTestCatalogues.ASLARITE)), false);
    assertThat(returns(blueprint)).containsExactly(tuple(0, CASING_RESOURCE, null, null, 0.015));
    ObjectNode tree = P4kTestCatalogues.tree();
    if ("null".equals(form)) {
      craftingGlobal(tree).putNull(EXCLUDED);
    } else {
      craftingGlobal(tree).set(EXCLUDED, P4kCells.withState(form));
    }

    runs.apply(P4kTestCatalogues.bytes(tree), false);

    assertThat(returns(blueprint))
        .containsExactly(
            tuple(0, CASING_RESOURCE, null, null, 0.015),
            tuple(1, P4kTestCatalogues.ASLARITE, aslarite, "Aslarite", 0.01));
  }

  @Test
  void aMissingListOfExcludedMaterials_keepsTheStoredReturns() {
    material("Aslarite");
    Blueprint blueprint = wikiBlueprint();
    runs.apply(P4kTestCatalogues.bytes(excluding(P4kTestCatalogues.ASLARITE)), false);
    ObjectNode tree = P4kTestCatalogues.tree();
    craftingGlobal(tree).remove(EXCLUDED);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(tree), false).runId();

    assertThat(returns(blueprint)).containsExactly(tuple(0, CASING_RESOURCE, null, null, 0.015));
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .extracting(P4kImportChange::getFieldName)
        .doesNotContain("dismantle_returns");
  }

  /**
   * Reads a blueprint's stored dismantle returns.
   *
   * @param blueprint the blueprint
   * @return the place, resource, material, name and quantity of each
   */
  private static List<Tuple> returns(Blueprint blueprint) {
    return blueprint.getDismantleReturns().stream()
        .map(row ->
            tuple(
                row.getOrderIndex(),
                row.getP4kResourceGuid(),
                row.getMaterial(),
                row.getWikiNameSnapshot(),
                row.getQuantityScu()))
        .toList();
  }

  /**
   * Builds the fixture with one more material no dismantle returns.
   *
   * @param resource the material's resource GUID
   * @return the catalogue
   */
  private static ObjectNode excluding(UUID resource) {
    ObjectNode tree = P4kTestCatalogues.tree();
    ArrayNode excluded = (ArrayNode) P4kReducedRecords.value(craftingGlobal(tree).get(EXCLUDED));
    JsonNode entry = excluded.get(0).deepCopy();
    ((ObjectNode) P4kReducedRecords.value(entry)).put("guid", resource.toString());
    excluded.add(entry);
    return tree;
  }

  private static ObjectNode craftingGlobal(ObjectNode tree) {
    return (ObjectNode) P4kReducedRecords.rows(tree, "configurations.craftingGlobal").get(0);
  }

  @Test
  void anUnchangedRecipe_isNeitherReportedNorRewritten() {
    Blueprint blueprint = wikiBlueprint();
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    BlueprintIngredient first = blueprint.getIngredients().getFirst();

    P4kImportResultDto second = runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(blueprint.getIngredients().getFirst()).isSameAs(first);
    assertThat(second.blueprintCategories().matched()).isEqualTo(2);
  }

  @Test
  void aWikiFillOfALineTheP4kLeftUnlinked_isNeitherReportedNorRewrittenByTheNextApply() {
    Blueprint blueprint = wikiBlueprint();
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    BlueprintIngredient casing = line(blueprint, CASING_RESOURCE);
    assertThat(casing.getMaterial()).isNull();
    Material wikiFill = material("Wiki casing");
    casing.setMaterial(wikiFill);

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(line(blueprint, CASING_RESOURCE)).isSameAs(casing);
    assertThat(casing.getMaterial()).isEqualTo(wikiFill);
  }

  @Test
  void theFirstApplyOverAWikiRecipe_keepsTheWikisSlotNameAndStatDirection() {
    Blueprint blueprint = wikiBlueprint();
    BlueprintRequirementGroup slot = new BlueprintRequirementGroup();
    slot.setOrderIndex(0);
    slot.setGroupKey("casing");
    slot.setName("Casing");
    slot.setKind("group");
    BlueprintRequirementModifier modifier = new BlueprintRequirementModifier();
    modifier.setOrderIndex(0);
    modifier.setPropertyKey("armor_damagemitigation");
    modifier.setBetterWhen("higher");
    slot.addModifier(modifier);
    blueprint.addRequirementGroup(slot);
    blueprintRepository.save(blueprint);

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    BlueprintRequirementGroup written = blueprint.getRequirementGroups().getFirst();
    assertThat(written.getGroupKey()).isEqualTo("CASING");
    assertThat(written.getName()).isEqualTo("Casing");
    assertThat(written.getModifiers().getFirst().getBetterWhen()).isEqualTo("higher");
  }

  @Test
  void twoWikiRecipesSharingTheKey_holdTheRecordForAGuidConflictAndNeitherIsRewritten() {
    Blueprint first = wikiBlueprint();
    Blueprint second = wikiBlueprint();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(first.getP4kUuid()).isNull();
    assertThat(second.getP4kUuid()).isNull();
    assertThat(first.getCraftTimeSeconds()).isEqualTo(999);
    assertThat(second.getCraftTimeSeconds()).isEqualTo(999);
    assertThat(
            reviewCaseRepository.findByKindAndGuidAndReason(
                P4kKind.BLUEPRINT, ARMS, P4kReviewReason.GUID_CONFLICT))
        .isPresent();
  }

  @Test
  void aMatchedRecipe_isNamedThroughItsProducedItem() {
    ObjectNode tree = P4kTestCatalogues.tree();
    GameItem produced = new GameItem();
    produced.setName("Current arms name");
    produced.setExternalUuid(
        UUID.fromString(
            P4kReducedRecords.text(
                P4kReducedRecords.blueprintPresentation(tree, ARMS), "producedItem")));
    gameItemRepository.save(produced);
    Blueprint blueprint = wikiBlueprint();
    blueprint.setOutputName("Stale Wiki arms name");

    runs.apply(P4kTestCatalogues.bytes(tree), false);

    assertThat(blueprint.getOutputItem()).isEqualTo(produced);
    assertThat(blueprint.getOutputName()).isEqualTo(produced.getName());
  }

  @Test
  void theAdminsMaterialForAResourceJoiningNoCommodity_survivesTheNextApply() {
    Material assigned = material("Casing Resource");
    Blueprint blueprint = wikiBlueprint();
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    P4kReviewCase open =
        reviewCaseRepository
            .findByKindAndGuidAndReason(
                P4kKind.COMMODITY, CASING_RESOURCE, P4kReviewReason.RESOURCE_JOIN_NONE)
            .orElseThrow();
    assertThat(line(blueprint, CASING_RESOURCE).getMaterial()).isNull();

    reviewService.resolve(
        open.getId(), P4kReviewResolution.ASSIGN, null, assigned.getId(), open.getVersion(), ADMIN);
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(line(blueprint, CASING_RESOURCE).getMaterial()).isEqualTo(assigned);
  }

  /**
   * Adds the LIVE stealth light-legs blueprint of p4kx 0.5.2, which chooses two of SEGMENT
   * PANELING, INSULATIVE LINER and PANEL COVERING: its record, presentation and tier rows as the
   * reduced export holds them.
   *
   * @param tree the catalogue
   * @throws IOException when the resource cannot be read
   */
  private static void addLegs(ObjectNode tree) throws IOException {
    JsonNode rows;
    try (InputStream in = P4kBlueprintImportTest.class.getResourceAsStream(LEGS_ROWS)) {
      rows = JsonMapper.builder().build().readTree(in);
    }
    for (Map.Entry<String, JsonNode> dataset : rows.properties()) {
      P4kReducedRecords.rows(tree, dataset.getKey()).addAll((ArrayNode) dataset.getValue());
    }
  }

  @Test
  void theLiveChoose2Of3Blueprint_importsAsTwoOfThreeOptionGroups() throws IOException {
    ObjectNode tree = P4kTestCatalogues.tree();
    addLegs(tree);
    Blueprint legs = new Blueprint();
    legs.setScwikiUuid(UUID.randomUUID());
    legs.setScwikiKey(LEGS_KEY);
    blueprintRepository.save(legs);

    runs.apply(P4kTestCatalogues.bytes(tree), false);

    assertThat(legs.getRequiredGroupCount()).isEqualTo(2);
    assertThat(legs.getRequirementGroups())
        .extracting(
            BlueprintRequirementGroup::getGroupKey, BlueprintRequirementGroup::getRequiredCount)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("SEGMENT PANELING", 1),
            org.assertj.core.groups.Tuple.tuple("INSULATIVE LINER", 1),
            org.assertj.core.groups.Tuple.tuple("PANEL COVERING", 1));
    assertThat(legs.getIngredients())
        .extracting(BlueprintIngredient::getQuantityScu)
        .containsExactly(0.03, 0.02, 0.03);
  }
}
