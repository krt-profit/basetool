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

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftedItemValues;
import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftedPartQualities;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityEffect;
import de.greluc.krt.profit.basetool.backend.blueprint.api.RecipeQualityRequest;
import de.greluc.krt.profit.basetool.backend.blueprint.api.RecipeQualityResponse;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatBaseDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintWeaponModeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads a crafted item's stored base values and computes its values at chosen qualities. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CraftedItemValueService implements CraftedItemValues {

  private final BlueprintRepository blueprintRepository;
  private final GameItemStatRepository gameItemStatRepository;
  private final GameItemWeaponModeRepository gameItemWeaponModeRepository;

  @Override
  public @NotNull Optional<RecipeQualityResponse> atQualities(
      @NotNull UUID blueprintId, @NotNull RecipeQualityRequest request) {
    return blueprintRepository.findById(blueprintId).map(recipe -> valuesOf(recipe, request));
  }

  @Override
  public @NotNull Map<CraftedPartQualities, QualityEffect> effectsOf(
      @NotNull Collection<CraftedPartQualities> parts) {
    if (parts.isEmpty()) {
      return Map.of();
    }
    Map<UUID, List<Blueprint>> recipes = new HashMap<>();
    Set<UUID> items = parts.stream().map(CraftedPartQualities::itemId).collect(Collectors.toSet());
    for (Blueprint recipe : blueprintRepository.findListedByOutputItemIdIn(items)) {
      GameItem item = recipe.getOutputItem();
      if (item != null && recipe.getP4kUuid() != null) {
        recipes.computeIfAbsent(item.getId(), _ -> new ArrayList<>()).add(recipe);
      }
    }
    Map<CraftedPartQualities, QualityEffect> effects = new HashMap<>();
    for (CraftedPartQualities part : parts) {
      Blueprint recipe = recipeOf(part, recipes.getOrDefault(part.itemId(), List.of()));
      if (recipe != null) {
        effects.put(part, RecipeQualityEffect.of(recipe, part.qualities()));
      }
    }
    return Collections.unmodifiableMap(effects);
  }

  /**
   * Picks the recipe a part was crafted by.
   *
   * @param part the part
   * @param options the recipes that craft its item
   * @return the named one, the only one when none is named, or {@code null}
   */
  @Nullable
  private static Blueprint recipeOf(
      @NotNull CraftedPartQualities part, @NotNull List<Blueprint> options) {
    UUID named = part.blueprintGuid();
    if (named == null) {
      return options.size() == 1 ? options.getFirst() : null;
    }
    return options.stream()
        .filter(option -> named.equals(option.getP4kUuid()))
        .findFirst()
        .orElse(null);
  }

  /**
   * Computes the values of a loaded recipe's item (REQ-INV-074). Must run inside the transaction
   * that loaded the recipe.
   *
   * @param recipe the recipe
   * @param request the branch and the qualities
   * @return the values
   */
  @NotNull
  RecipeQualityResponse valuesOf(@NotNull Blueprint recipe, @NotNull RecipeQualityRequest request) {
    GameItem item = recipe.getOutputItem();
    return RecipeQualities.of(recipe, baseStats(item), storedModes(item), request);
  }

  /**
   * Reads the stored stat base values of a recipe's crafted item (REQ-INV-069).
   *
   * @param outputItem the crafted item, or {@code null} when the recipe names none
   * @return the base values ordered by property key; empty when none is stored
   */
  @NotNull
  List<BlueprintStatBaseDto> baseStats(@Nullable GameItem outputItem) {
    if (outputItem == null || outputItem.getId() == null) {
      return List.of();
    }
    return gameItemStatRepository.findByGameItemId(outputItem.getId()).stream()
        .map(BlueprintStatBaseDto::of)
        .sorted(Comparator.comparing(BlueprintStatBaseDto::propertyKey))
        .toList();
  }

  /**
   * Reads the stored base values per fire mode and ammunition of a recipe's crafted weapon
   * (REQ-P4K-030).
   *
   * @param outputItem the crafted item, or {@code null} when the recipe names none
   * @return the entries in list order; empty when none is stored
   */
  @NotNull
  List<BlueprintWeaponModeDto> weaponModes(@Nullable GameItem outputItem) {
    return BlueprintWeaponModeDto.of(storedModes(outputItem));
  }

  @NotNull
  private List<GameItemWeaponMode> storedModes(@Nullable GameItem outputItem) {
    return outputItem == null || outputItem.getId() == null
        ? List.of()
        : gameItemWeaponModeRepository.findByGameItemIdOrderByPosition(outputItem.getId());
  }
}
