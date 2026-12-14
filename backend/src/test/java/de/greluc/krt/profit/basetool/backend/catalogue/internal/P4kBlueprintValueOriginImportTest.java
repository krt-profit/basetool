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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import java.util.List;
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
 * An APPLY stores the origin of every blueprint value it states, the recipe and the dismantle
 * returns as one value each, bound to the value, and a preview stores none (REQ-P4K-085).
 */
@SpringBootTest
@Transactional
class P4kBlueprintValueOriginImportTest {

  /** The fixture's light-armour blueprint. */
  private static final UUID ARMS = UUID.fromString("0037f308-adfc-4c4e-994f-cd477e895aab");

  /** The light-armour blueprint's key, which a SC Wiki blueprint carries. */
  private static final String ARMS_KEY = "BP_CRAFT_vgl_armor_light_arms_01_01_20";

  /** The fixture's heavy-armour blueprint, created by a run that creates its produced item. */
  private static final UUID HEAVY = UUID.fromString("005d95db-96ca-45b7-9647-7e7537b8fac8");

  /** The dismantle process {@code GlobalGenericDismantle}. */
  private static final UUID DISMANTLE = UUID.fromString("f4e2e342-a389-47c9-82be-f35824c570de");

  /** The marker p4kx writes on each sourced cell. */
  private static final String MARKER = "containsEncryptedSource";

  /** The columns a blueprint's dismantle sets. */
  private static final List<String> DISMANTLE_COLUMNS =
      List.of(
          "dismantle_time_seconds",
          "p4k_dismantle_time_seconds",
          "dismantle_efficiency",
          "p4k_dismantle_efficiency",
          "dismantle_returns");

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private BlueprintRepository blueprintRepository;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesTheOriginOfEveryValueOfAMatchedAndOfACreatedBlueprint() {
    Blueprint matched = wikiBlueprint();

    runs.apply(P4kTestCatalogues.fixtureBytes(), true);

    assertEveryValueUnencrypted(matched);
    assertEveryValueUnencrypted(blueprintRepository.findByP4kUuid(HEAVY).orElseThrow());
  }

  @Test
  void anEncryptedCost_makesTheRecipeAndTheReturnsOfItsTierEncrypted() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode tier = P4kReducedRecords.blueprintTiers(root, ARMS).getFirst();
    ObjectNode casing = P4kReducedRecords.cost(tier, 0, 0);
    ((ObjectNode) P4kReducedRecords.meaning(casing).get("quantityScu")).put(MARKER, true);
    Blueprint arms = wikiBlueprint();

    runs.apply(P4kTestCatalogues.bytes(root), true);

    assertThat(recipeOrigin(arms)).isEqualTo(ENCRYPTED);
    assertThat(returnsOrigin(arms)).isEqualTo(ENCRYPTED);
    assertThat(origin(arms, "craft_time_seconds", arms.getCraftTimeSeconds()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origin(arms, "dismantle_efficiency", arms.getDismantleEfficiency()))
        .isEqualTo(UNENCRYPTED);
  }

  @Test
  void anEncryptedEfficiency_makesTheEfficiencyAndTheReturnsEncrypted() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode process =
        P4kReducedRecords.row(root, "definitions.dismantleProcesses", "guid", DISMANTLE.toString());
    ObjectNode data =
        (ObjectNode)
            P4kReducedRecords.value(
                P4kReducedRecords.value(process.get("blueprint")).get("processSpecificData"));
    ((ObjectNode) data.get("efficiency")).put(MARKER, true);
    Blueprint arms = wikiBlueprint();

    runs.apply(P4kTestCatalogues.bytes(root), true);

    assertThat(origin(arms, "dismantle_efficiency", arms.getDismantleEfficiency()))
        .isEqualTo(ENCRYPTED);
    assertThat(origin(arms, "p4k_dismantle_efficiency", arms.getP4kDismantleEfficiency()))
        .isEqualTo(ENCRYPTED);
    assertThat(returnsOrigin(arms)).isEqualTo(ENCRYPTED);
    assertThat(origin(arms, "dismantle_time_seconds", arms.getDismantleTimeSeconds()))
        .isEqualTo(UNENCRYPTED);
    assertThat(recipeOrigin(arms)).isEqualTo(UNENCRYPTED);
  }

  @Test
  void theNamesTheWikiMayFill_keepTheRecipeAttested_whileAChangedQuantityRemovesIt() {
    Blueprint arms = wikiBlueprint();
    runs.apply(P4kTestCatalogues.fixtureBytes(), true);
    BlueprintRequirementGroup slot = arms.getRequirementGroups().getFirst();

    slot.setName("Wiki slot name");
    slot.getModifiers().getFirst().setLabel("Wiki stat label");

    assertThat(recipeOrigin(arms)).isEqualTo(UNENCRYPTED);

    arms.getIngredients().getFirst().setQuantityScu(9.0);

    assertThat(recipeOrigin(arms)).isNull();
  }

  @Test
  void aLaterRunWithoutTheDismantle_removesTheDismantleAttestations() {
    Blueprint arms = wikiBlueprint();
    runs.apply(P4kTestCatalogues.fixtureBytes(), true);
    assertThat(returnsOrigin(arms)).isEqualTo(UNENCRYPTED);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.blueprintPresentation(root, ARMS).remove("dismantle");

    runs.apply(P4kTestCatalogues.bytes(root), true);

    assertThat(arms.getP4kValueOrigins().columns())
        .doesNotContainKeys(DISMANTLE_COLUMNS.toArray(String[]::new));
    assertThat(recipeOrigin(arms)).isEqualTo(UNENCRYPTED);
  }

  @Test
  void aPreview_storesNoOrigin() {
    Blueprint arms = wikiBlueprint();

    runs.preview(P4kTestCatalogues.fixtureBytes());

    assertThat(arms.getP4kValueOrigins()).isEqualTo(P4kValueOrigins.NONE);
  }

  /**
   * Asserts that every value the P4K leads on a blueprint is attested as unencrypted.
   *
   * @param blueprint the blueprint after an APPLY of the fixture
   */
  private static void assertEveryValueUnencrypted(@NotNull Blueprint blueprint) {
    assertThat(blueprint.getOutputItem()).isNotNull();
    assertThat(blueprint.getDismantleReturns()).isNotEmpty();
    assertThat(origin(blueprint, "scwiki_key", blueprint.getScwikiKey())).isEqualTo(UNENCRYPTED);
    assertThat(origin(blueprint, "output_item_id", blueprint.getOutputItem()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origin(blueprint, "output_name", blueprint.getOutputName())).isEqualTo(UNENCRYPTED);
    assertThat(origin(blueprint, "produced_item_guid", blueprint.getProducedItemGuid()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origin(blueprint, "category_id", blueprint.getCategory())).isEqualTo(UNENCRYPTED);
    assertThat(origin(blueprint, "craft_time_seconds", blueprint.getCraftTimeSeconds()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origin(blueprint, "p4k_craft_time_seconds", blueprint.getP4kCraftTimeSeconds()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origin(blueprint, "is_available_by_default", blueprint.getIsAvailableByDefault()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origin(blueprint, "p4k_default_available", blueprint.getP4kDefaultAvailable()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origin(blueprint, "dismantle_time_seconds", blueprint.getDismantleTimeSeconds()))
        .isEqualTo(UNENCRYPTED);
    assertThat(
            origin(blueprint, "p4k_dismantle_time_seconds", blueprint.getP4kDismantleTimeSeconds()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origin(blueprint, "dismantle_efficiency", blueprint.getDismantleEfficiency()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origin(blueprint, "p4k_dismantle_efficiency", blueprint.getP4kDismantleEfficiency()))
        .isEqualTo(UNENCRYPTED);
    assertThat(recipeOrigin(blueprint)).isEqualTo(UNENCRYPTED);
    assertThat(returnsOrigin(blueprint)).isEqualTo(UNENCRYPTED);
  }

  @Nullable
  private static P4kValueOrigin origin(
      @NotNull Blueprint blueprint, @NotNull String column, @Nullable Object stored) {
    return blueprint.getP4kValueOrigins().originOf(column, stored);
  }

  @Nullable
  private static P4kValueOrigin recipeOrigin(@NotNull Blueprint blueprint) {
    return origin(
        blueprint,
        "requirement_groups",
        P4kRecipeOriginValues.of(P4kBlueprintRecipe.stored(blueprint)));
  }

  @Nullable
  private static P4kValueOrigin returnsOrigin(@NotNull Blueprint blueprint) {
    return origin(
        blueprint,
        "dismantle_returns",
        P4kRecipeOriginValues.ofReturns(P4kBlueprintRecipe.storedReturns(blueprint)));
  }

  @NotNull
  private Blueprint wikiBlueprint() {
    Blueprint blueprint = new Blueprint();
    blueprint.setScwikiUuid(UUID.randomUUID());
    blueprint.setScwikiKey(ARMS_KEY);
    blueprint.setCraftTimeSeconds(999);
    return blueprintRepository.save(blueprint);
  }
}
