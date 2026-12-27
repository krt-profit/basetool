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

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftedValue;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityEffect;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityEntry;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityEvaluation;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityFormula;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityRecipes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The effect of a stored recipe at chosen qualities, evaluated through {@link QualityFormula}.
 *
 * @param evaluated the formula's result
 * @param fireRateAssumptions the assumptions behind a changed fire rate
 */
record RecipeQualityEffect(
    @NotNull QualityEvaluation.Evaluated evaluated,
    @NotNull @Unmodifiable List<ValueAssumption> fireRateAssumptions)
    implements QualityEffect {

  /**
   * Evaluates a recipe. A quality on a position the recipe does not take one for is left out.
   *
   * @param recipe the recipe; its groups and modifiers are read
   * @param qualities the qualities from 0 to 1000 by recipe position
   * @return the effect
   */
  @NotNull
  static RecipeQualityEffect of(
      @NotNull Blueprint recipe, @NotNull Map<BlueprintRecipePosition, Integer> qualities) {
    Set<BlueprintRecipePosition> taken = CraftingRecipeService.qualityPositions(recipe);
    List<QualityEntry> entries =
        qualities.entrySet().stream()
            .filter(entry -> taken.contains(entry.getKey()))
            .map(entry -> new QualityEntry(entry.getKey(), entry.getValue()))
            .toList();
    return switch (QualityFormula.evaluate(QualityRecipes.of(recipe, Set.of()), entries)) {
      case QualityEvaluation.Rejected rejected ->
          throw new IllegalStateException("Qualities rejected: " + rejected.rejection());
      case QualityEvaluation.Evaluated evaluated ->
          new RecipeQualityEffect(evaluated, QualityAssumptions.ofFireRate(recipe.getOutputItem()));
    };
  }

  @Override
  public @NotNull CraftedValue valueOf(
      @NotNull BlueprintStatProperty property, @Nullable Double base) {
    Double value = evaluated.valueOf(property.getPropertyKey(), base).value();
    List<ValueAssumption> assumptions =
        property == BlueprintStatProperty.WEAPON_FIRE_RATE
            ? RecipeQualities.whenChanged(base, value, fireRateAssumptions)
            : List.of();
    return new CraftedValue(value, assumptions);
  }
}
