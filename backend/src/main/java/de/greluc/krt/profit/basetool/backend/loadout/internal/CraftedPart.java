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
import de.greluc.krt.profit.basetool.backend.blueprint.api.RecipeChoice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The recorded crafting of a part against the recipes of the current Build (REQ-LOADOUT-017).
 *
 * @param recipe the recorded recipe, or the only one when none is recorded; {@code null} when the
 *     Build lacks it or several are possible
 * @param blueprintGone whether a recipe is recorded that the Build lacks
 * @param counting the qualities that count, by recipe position
 * @param flagged the qualities whose blueprint or position is gone, by recipe position
 */
record CraftedPart(
    @Nullable CraftingRecipe recipe,
    boolean blueprintGone,
    @NotNull @Unmodifiable Map<BlueprintRecipePosition, Integer> counting,
    @NotNull @Unmodifiable Map<BlueprintRecipePosition, Integer> flagged) {

  /**
   * Compares what is recorded with the recipes.
   *
   * @param provenance what the member recorded
   * @param recipes the recipes that craft the part
   * @return the recipe with the qualities that count and those that do not
   */
  static @NotNull CraftedPart of(
      @NotNull Provenance provenance, @NotNull List<CraftingRecipe> recipes) {
    CraftingRecipe recipe =
        RecipeChoice.of(provenance.blueprintGuid(), recipes, CraftingRecipe::blueprintGuid);
    Map<BlueprintRecipePosition, Integer> counting = new LinkedHashMap<>();
    Map<BlueprintRecipePosition, Integer> flagged = new LinkedHashMap<>();
    provenance
        .qualities()
        .forEach((position, quality) -> {
          boolean counts = recipe != null && recipe.qualityPositions().contains(position);
          (counts ? counting : flagged).put(position, quality);
        });
    return new CraftedPart(
        recipe,
        recipe == null && provenance.blueprintGuid() != null,
        Map.copyOf(counting),
        Map.copyOf(flagged));
  }
}
