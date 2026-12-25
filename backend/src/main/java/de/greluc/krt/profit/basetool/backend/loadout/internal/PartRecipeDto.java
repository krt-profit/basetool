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

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftingRecipe;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePositionDto;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A blueprint that crafts a part of a loadout (REQ-LOADOUT-007).
 *
 * @param itemId the part
 * @param blueprintGuid the blueprint's P4K GUID
 * @param name the name of what it crafts, or {@code null} when the catalogue states none
 * @param qualities the positions that take a quality, in recipe order; none for a recipe with a
 *     real choice between ingredients
 */
public record PartRecipeDto(
    @NotNull UUID itemId,
    @NotNull UUID blueprintGuid,
    @Nullable String name,
    @NotNull @Unmodifiable List<RecipeQualityDto> qualities) {

  /**
   * Copies the list.
   *
   * @param itemId the part
   * @param blueprintGuid the blueprint's P4K GUID
   * @param name the name of what it crafts
   * @param qualities the positions that take a quality
   */
  public PartRecipeDto {
    qualities = List.copyOf(qualities);
  }

  /**
   * Lists the recipes of some parts.
   *
   * @param recipes the recipes by part
   * @return the recipes by part and GUID
   */
  static @NotNull List<PartRecipeDto> listOf(@NotNull Map<UUID, List<CraftingRecipe>> recipes) {
    return recipes.entrySet().stream()
        .flatMap(part -> part.getValue().stream().map(recipe -> of(part.getKey(), recipe)))
        .sorted(
            Comparator.comparing(PartRecipeDto::itemId).thenComparing(PartRecipeDto::blueprintGuid))
        .toList();
  }

  private static @NotNull PartRecipeDto of(@NotNull UUID itemId, @NotNull CraftingRecipe recipe) {
    return new PartRecipeDto(
        itemId,
        recipe.blueprintGuid(),
        recipe.name(),
        recipe.qualitySlots().stream()
            .map(slot ->
                new RecipeQualityDto(BlueprintRecipePositionDto.of(slot.position()), slot.name()))
            .toList());
  }
}
