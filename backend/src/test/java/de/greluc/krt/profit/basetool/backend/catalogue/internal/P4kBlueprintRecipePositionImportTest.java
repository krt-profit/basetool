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
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCostRoot;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIngredient;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementModifier;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * An APPLY stores the position of every P4K recipe slot and modifier, the key a crafting quality
 * belongs to, and gives a matching recipe whose positions differ them without rewriting it
 * (REQ-P4K-027).
 */
@SpringBootTest
@Transactional
class P4kBlueprintRecipePositionImportTest {

  /** The class name of the LIVE stealth light-legs blueprint, whose cost chooses two of three. */
  private static final String LEGS_KEY = "BP_CRAFT_thp_light_legs_01_01_01";

  /** The legs blueprint's rows of the reduced LIVE export, by dataset path. */
  private static final String LEGS_ROWS = "/p4k/blueprint-choose-2-of-3-live-reduced.json";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private BlueprintRepository blueprintRepository;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  /**
   * Builds the catalogue fixture with the legs blueprint's rows added.
   *
   * @return the catalogue
   * @throws IOException when the resource cannot be read
   */
  private static ObjectNode legsCatalogue() throws IOException {
    ObjectNode tree = P4kTestCatalogues.tree();
    JsonNode rows;
    try (InputStream in =
        P4kBlueprintRecipePositionImportTest.class.getResourceAsStream(LEGS_ROWS)) {
      rows = JsonMapper.builder().build().readTree(in);
    }
    for (Map.Entry<String, JsonNode> dataset : rows.properties()) {
      P4kReducedRecords.rows(tree, dataset.getKey()).addAll((ArrayNode) dataset.getValue());
    }
    return tree;
  }

  private Blueprint wikiLegs() {
    Blueprint legs = new Blueprint();
    legs.setScwikiUuid(UUID.randomUUID());
    legs.setScwikiKey(LEGS_KEY);
    return blueprintRepository.save(legs);
  }

  private static BlueprintRecipePosition mandatory(Integer... options) {
    return new BlueprintRecipePosition(0, BlueprintCostRoot.MANDATORY, null, List.of(options));
  }

  @Test
  void eachOptionGroupAndItsModifiers_carryTheOptionsPositionBelowTheMandatoryCost()
      throws IOException {
    Blueprint legs = wikiLegs();

    runs.apply(P4kTestCatalogues.bytes(legsCatalogue()), false);

    assertThat(legs.getRequirementGroups())
        .extracting(BlueprintRequirementGroup::getRecipePosition)
        .containsExactly(mandatory(0), mandatory(1), mandatory(2));
    for (int g = 0; g < legs.getRequirementGroups().size(); g++) {
      assertThat(legs.getRequirementGroups().get(g).getModifiers())
          .isNotEmpty()
          .extracting(BlueprintRequirementModifier::getRecipePosition)
          .containsOnly(mandatory(g));
    }
  }

  @Test
  void aRecipeWideModifier_carriesTheMandatoryCostsPosition() {
    ObjectNode tree = P4kTestCatalogues.tree();
    ObjectNode tier =
        P4kReducedRecords.blueprintTiers(
                tree, UUID.fromString("0037f308-adfc-4c4e-994f-cd477e895aab"))
            .getFirst();
    JsonNode casingModifiers =
        P4kReducedRecords.value(
            P4kReducedRecords.context(P4kReducedRecords.cost(tier, 0)).get("modifiers"));
    P4kReducedRecords.context(P4kReducedRecords.cost(tier))
        .putArray("modifiers")
        .add(casingModifiers.get(0).deepCopy());
    Blueprint arms = new Blueprint();
    arms.setScwikiUuid(UUID.randomUUID());
    arms.setScwikiKey("BP_CRAFT_vgl_armor_light_arms_01_01_20");
    blueprintRepository.save(arms);

    runs.apply(P4kTestCatalogues.bytes(tree), false);

    assertThat(arms.getRecipeModifiers())
        .extracting(BlueprintRequirementModifier::getRecipePosition)
        .containsExactly(mandatory());
  }

  @Test
  void aMatchingRecipeWithoutPositions_getsThemWithoutBeingRewritten() throws IOException {
    ObjectNode tree = legsCatalogue();
    Blueprint legs = wikiLegs();
    runs.apply(P4kTestCatalogues.bytes(tree), false);
    BlueprintIngredient firstLine = legs.getIngredients().getFirst();
    BlueprintRequirementGroup firstGroup = legs.getRequirementGroups().getFirst();
    legs.getRequirementGroups()
        .forEach(group -> {
          group.setRecipePosition(null);
          group.getModifiers().forEach(modifier -> modifier.setRecipePosition(null));
        });
    blueprintRepository.flush();

    runs.apply(P4kTestCatalogues.bytes(tree), false);

    assertThat(legs.getIngredients().getFirst()).isSameAs(firstLine);
    assertThat(legs.getRequirementGroups().getFirst()).isSameAs(firstGroup);
    assertThat(firstGroup.getRecipePosition()).isEqualTo(mandatory(0));
    assertThat(firstGroup.getModifiers())
        .extracting(BlueprintRequirementModifier::getRecipePosition)
        .containsOnly(mandatory(0));
  }

  @Test
  void aSlotOfABlueprintTheCatalogueDoesNotHold_keepsNoPosition() {
    Blueprint wikiOnly = new Blueprint();
    wikiOnly.setScwikiUuid(UUID.randomUUID());
    wikiOnly.setScwikiKey("BP_CRAFT_not_in_the_catalogue");
    BlueprintRequirementGroup slot = new BlueprintRequirementGroup();
    slot.setOrderIndex(0);
    slot.setGroupKey("casing");
    slot.setName("Casing");
    slot.setKind("group");
    wikiOnly.addRequirementGroup(slot);
    blueprintRepository.save(wikiOnly);

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    blueprintRepository.flush();

    assertThat(slot.getRecipePosition()).isNull();
  }
}
