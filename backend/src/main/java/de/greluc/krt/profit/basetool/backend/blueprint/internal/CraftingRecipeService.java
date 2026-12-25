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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftingRecipe;
import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftingRecipeReader;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprint;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintRepository;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ProductKeys;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualitySlot;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityRecipes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementModifier;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the recipes that craft items with a number of queries independent of the items. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class CraftingRecipeService implements CraftingRecipeReader {

  private final BlueprintRepository blueprints;
  private final PersonalBlueprintRepository personalBlueprints;
  private final ProductKeys productKeys;

  @Override
  public @NotNull Map<UUID, List<CraftingRecipe>> recipesOf(@NotNull Collection<UUID> itemIds) {
    Map<UUID, List<CraftingRecipe>> recipes = new HashMap<>();
    byItem(itemIds)
        .forEach((itemId, crafting) -> {
          List<CraftingRecipe> known =
              crafting.stream()
                  .filter(recipe -> recipe.getP4kUuid() != null)
                  .map(CraftingRecipeService::recipe)
                  .sorted(Comparator.comparing(CraftingRecipe::blueprintGuid))
                  .toList();
          if (!known.isEmpty()) {
            recipes.put(itemId, known);
          }
        });
    return Map.copyOf(recipes);
  }

  @Override
  public @NotNull Map<UUID, Boolean> ownedBlueprints(
      @NotNull UUID userId, @NotNull Collection<UUID> itemIds) {
    Map<UUID, Set<String>> keys = new HashMap<>();
    byItem(itemIds)
        .forEach((itemId, crafting) ->
            keys.put(itemId, crafting.stream().map(this::key).collect(Collectors.toSet())));
    if (keys.isEmpty()) {
      return Map.of();
    }
    Set<String> asked = new HashSet<>();
    keys.values().forEach(asked::addAll);
    Set<String> owned =
        personalBlueprints.findAllByOwnerUserIdAndProductKeyIn(userId, asked).stream()
            .map(PersonalBlueprint::getProductKey)
            .collect(Collectors.toSet());
    return keys.entrySet().stream()
        .collect(
            Collectors.toUnmodifiableMap(
                Map.Entry::getKey, entry -> entry.getValue().stream().anyMatch(owned::contains)));
  }

  /**
   * Reads the listed recipes of some items.
   *
   * @param itemIds the items
   * @return the recipes by item, without an item no recipe crafts
   */
  private @NotNull Map<UUID, List<Blueprint>> byItem(@NotNull Collection<UUID> itemIds) {
    if (itemIds.isEmpty()) {
      return Map.of();
    }
    Map<UUID, List<Blueprint>> recipes = new HashMap<>();
    for (Blueprint recipe : blueprints.findListedByOutputItemIdIn(itemIds)) {
      GameItem item = recipe.getOutputItem();
      if (item != null) {
        recipes.computeIfAbsent(item.getId(), _ -> new ArrayList<>()).add(recipe);
      }
    }
    return Collections.unmodifiableMap(recipes);
  }

  /**
   * Maps a stored recipe.
   *
   * @param recipe the recipe, which has a P4K GUID
   * @return the recipe with the positions that take a quality
   */
  private static @NotNull CraftingRecipe recipe(@NotNull Blueprint recipe) {
    return new CraftingRecipe(
        recipe.getId(), recipe.getP4kUuid(), recipe.getOutputName(), qualitySlots(recipe));
  }

  /**
   * Lists the positions that take a quality with the ingredient slot each belongs to.
   *
   * @param recipe the recipe
   * @return the positions in recipe order
   */
  private static @NotNull List<QualitySlot> qualitySlots(@NotNull Blueprint recipe) {
    Map<BlueprintRecipePosition, QualitySlot> named = new LinkedHashMap<>();
    collect(recipe.getRecipeModifiers(), null, named);
    for (BlueprintRequirementGroup group : recipe.getRequirementGroups()) {
      collect(group.getModifiers(), StringNormalization.blankToNull(group.getName()), named);
    }
    named.keySet().retainAll(qualityPositions(recipe));
    return List.copyOf(named.values());
  }

  private static void collect(
      @NotNull List<BlueprintRequirementModifier> modifiers,
      @Nullable String slotName,
      @NotNull Map<BlueprintRecipePosition, QualitySlot> named) {
    for (BlueprintRequirementModifier modifier : modifiers) {
      BlueprintRecipePosition position = modifier.getRecipePosition();
      if (position != null) {
        named.putIfAbsent(position, new QualitySlot(position, slotName));
      }
    }
  }

  /**
   * Lists the positions of a recipe a quality can be stated for.
   *
   * @param recipe the recipe
   * @return the positions, none for a recipe with a real choice between ingredients
   */
  static @NotNull Set<BlueprintRecipePosition> qualityPositions(@NotNull Blueprint recipe) {
    return QualityRecipes.hasChoice(recipe)
        ? Set.of()
        : QualityRecipes.of(recipe, Set.of()).activePositions();
  }

  /**
   * Returns the key of the product a recipe crafts.
   *
   * @param recipe the recipe
   * @return the key a personal blueprint is owned by
   */
  private @NotNull String key(@NotNull Blueprint recipe) {
    return productKeys.of(recipe.getProducedItemGuid(), recipe.getOutputName());
  }
}
