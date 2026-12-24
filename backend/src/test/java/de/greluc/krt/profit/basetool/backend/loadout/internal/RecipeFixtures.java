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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprint;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintRepository;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ProductKeys;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCostRoot;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintModifierValueKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePositionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementModifier;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.loadout.api.PartQualityDto;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationContext;

/** Seeds recipes of the P4K catalogue whose positions take a crafting quality. */
final class RecipeFixtures {

  private final BlueprintRepository blueprints;
  private final GameItemRepository items;
  private final PersonalBlueprintRepository personalBlueprints;

  /**
   * Reads the repositories.
   *
   * @param context the test's application context
   */
  RecipeFixtures(@NotNull ApplicationContext context) {
    blueprints = context.getBean(BlueprintRepository.class);
    items = context.getBean(GameItemRepository.class);
    personalBlueprints = context.getBean(PersonalBlueprintRepository.class);
  }

  /**
   * Stores a recipe whose option groups each raise the item's health from the factor 1 at quality 0
   * to 1.2 at 1000.
   *
   * @param itemId the item it crafts
   * @param options the number of option groups
   * @param required how many of them a craft takes, or {@code null} for all
   * @return the stored recipe
   */
  @NotNull
  Blueprint recipe(@NotNull UUID itemId, int options, @Nullable Integer required) {
    return recipe(itemId, options, required, "health_maxhealth");
  }

  /**
   * Stores a recipe whose option groups each scale one value from the factor 1 at quality 0 to 1.2
   * at 1000.
   *
   * @param itemId the item it crafts
   * @param options the number of option groups
   * @param required how many of them a craft takes, or {@code null} for all
   * @param propertyKey the value they scale
   * @return the stored recipe
   */
  @NotNull
  Blueprint recipe(
      @NotNull UUID itemId, int options, @Nullable Integer required, @NotNull String propertyKey) {
    Blueprint recipe = new Blueprint();
    recipe.setP4kUuid(UUID.randomUUID());
    recipe.setP4kRecipe(true);
    recipe.setOutputItem(items.findById(itemId).orElseThrow());
    recipe.setOutputName(recipe.getOutputItem().getName());
    recipe.setProducedItemGuid(UUID.randomUUID());
    recipe.setRequiredGroupCount(required);
    for (int option = 0; option < options; option++) {
      recipe.addRequirementGroup(group(option, propertyKey));
    }
    return blueprints.saveAndFlush(recipe);
  }

  /**
   * Makes a member own the product a recipe crafts.
   *
   * @param recipe the recipe
   * @param userId the member
   * @return the owned blueprint
   */
  @NotNull
  PersonalBlueprint owned(@NotNull Blueprint recipe, @NotNull UUID userId) {
    PersonalBlueprint owned = new PersonalBlueprint();
    owned.setOwnerUserId(userId);
    owned.setProductKey(ProductKeys.guidKey(recipe.getProducedItemGuid()));
    owned.setProductName(recipe.getOutputName());
    return personalBlueprints.saveAndFlush(owned);
  }

  /**
   * Names the position of an option group of the mandatory cost.
   *
   * @param option the group's index
   * @return the position
   */
  static @NotNull BlueprintRecipePosition position(int option) {
    return new BlueprintRecipePosition(0, BlueprintCostRoot.MANDATORY, null, List.of(option));
  }

  /**
   * States the quality of an option group.
   *
   * @param option the group's index
   * @param quality the quality
   * @return the quality as a save sends it
   */
  static @NotNull PartQualityDto quality(int option, int quality) {
    return new PartQualityDto(BlueprintRecipePositionDto.of(position(option)), quality);
  }

  private static @NotNull BlueprintRequirementGroup group(int option, @NotNull String propertyKey) {
    BlueprintRequirementModifier modifier = new BlueprintRequirementModifier();
    modifier.setPropertyKey(propertyKey);
    modifier.setValueKind(BlueprintModifierValueKind.MULTIPLIER);
    modifier.setValueRangeType("linear");
    modifier.setQualityMin(0.0);
    modifier.setQualityMax(1000.0);
    modifier.setModifierAtMinQuality(1.0);
    modifier.setModifierAtMaxQuality(1.2);
    modifier.setRecipePosition(position(option));
    modifier.setOrderIndex(0);
    BlueprintRequirementGroup group = new BlueprintRequirementGroup();
    group.setRecipePosition(position(option));
    group.setOrderIndex(option);
    group.addModifier(modifier);
    return group;
  }
}
