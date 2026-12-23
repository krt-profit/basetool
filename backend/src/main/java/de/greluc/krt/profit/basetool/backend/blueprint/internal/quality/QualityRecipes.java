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

package de.greluc.krt.profit.basetool.backend.blueprint.internal.quality;

import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityState;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintModifierSegment;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementModifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Builds the {@link QualityRecipe} of a stored recipe with its branch chosen (REQ-INV-074): the
 * recipe-wide modifiers, the chosen option groups of a choose-n recipe, or every option group of
 * another, and the optional groups the member includes, in recipe order.
 *
 * <p>A modifier without a recipe position or value kind, as the SC Wiki writes them, takes no part.
 * A choose-n recipe whose number of chosen option groups differs from its count leaves every value
 * an unchosen option group, or with too many chosen every option group, names {@link
 * QualityState#SELECTION_REQUIRED}.
 */
public final class QualityRecipes {

  private static final String LINEAR = "linear";

  private QualityRecipes() {}

  /**
   * Builds the evaluable recipe.
   *
   * @param recipe the stored recipe; its groups, modifiers and segments are read
   * @param chosenGroups the recipe positions of the chosen option groups and of the included
   *     optional groups
   * @return the recipe with its branch chosen
   */
  @NotNull
  public static QualityRecipe of(
      @NotNull Blueprint recipe, @NotNull Set<BlueprintRecipePosition> chosenGroups) {
    Set<BlueprintRecipePosition> active = new HashSet<>();
    List<QualityContribution> contributions = new ArrayList<>();
    Set<String> unresolved = new HashSet<>();
    recipe.getRecipeModifiers().forEach(modifier -> add(modifier, active, contributions));
    List<BlueprintRequirementGroup> options =
        recipe.getRequirementGroups().stream().filter(group -> !group.isOptional()).toList();
    Integer required = recipe.getRequiredGroupCount();
    int count = required == null ? options.size() : Math.min(required, options.size());
    boolean choosing = count < options.size();
    long chosen = options.stream().filter(group -> isChosen(group, chosenGroups)).count();
    boolean resolved = !choosing || chosen == count;
    for (BlueprintRequirementGroup group : recipe.getRequirementGroups()) {
      boolean picked = isChosen(group, chosenGroups);
      if (group.isOptional()) {
        if (picked) {
          group.getModifiers().forEach(modifier -> add(modifier, active, contributions));
        }
      } else if (!choosing || (resolved && picked) || (!resolved && picked && chosen < count)) {
        group.getModifiers().forEach(modifier -> add(modifier, active, contributions));
      } else if (!resolved) {
        group.getModifiers().stream()
            .map(BlueprintRequirementModifier::getPropertyKey)
            .filter(key -> key != null)
            .forEach(unresolved::add);
      }
    }
    return new QualityRecipe(active, contributions, unresolved);
  }

  /**
   * Tests whether the member chose a group.
   *
   * @param group the group
   * @param chosenGroups the chosen positions
   * @return {@code true} when the group has a position the member chose
   */
  private static boolean isChosen(
      @NotNull BlueprintRequirementGroup group,
      @NotNull Set<BlueprintRecipePosition> chosenGroups) {
    BlueprintRecipePosition position = group.getRecipePosition();
    return position != null && chosenGroups.contains(position);
  }

  /**
   * Adds one modifier of an active position.
   *
   * @param modifier the modifier
   * @param active receives its position
   * @param contributions receives the modifier
   */
  private static void add(
      @NotNull BlueprintRequirementModifier modifier,
      @NotNull Set<BlueprintRecipePosition> active,
      @NotNull List<QualityContribution> contributions) {
    BlueprintRecipePosition position = modifier.getRecipePosition();
    String target = modifier.getPropertyKey();
    if (position == null || modifier.getValueKind() == null || target == null) {
      return;
    }
    active.add(position);
    contributions.add(
        new QualityContribution(
            position,
            modifier.getPropertyGuid() == null ? target : modifier.getPropertyGuid().toString(),
            target,
            modifier.getValueKind(),
            curve(modifier)));
  }

  /**
   * Builds a modifier's curve from its stored segments and band.
   *
   * @param modifier the modifier
   * @return the curve
   */
  @NotNull
  static QualityCurve curve(@NotNull BlueprintRequirementModifier modifier) {
    String rangeType = modifier.getValueRangeType();
    List<CurveSegment> segments = new ArrayList<>();
    for (BlueprintModifierSegment segment : modifier.getSegments()) {
      segments.add(
          CurveSegment.authored(
              segment.getQualityMin(),
              segment.getQualityMax(),
              segment.getModifierAtStart(),
              segment.getModifierAtEnd()));
    }
    return new QualityCurve(
        rangeType != null && !LINEAR.equalsIgnoreCase(rangeType), segments, band(modifier));
  }

  /**
   * Builds a modifier's band.
   *
   * @param modifier the modifier
   * @return the band, or {@code null} when it states no part of one
   */
  @Nullable
  private static CurveSegment band(@NotNull BlueprintRequirementModifier modifier) {
    if (modifier.getQualityMin() == null
        && modifier.getQualityMax() == null
        && modifier.getModifierAtMinQuality() == null
        && modifier.getModifierAtMaxQuality() == null) {
      return null;
    }
    return CurveSegment.authored(
        modifier.getQualityMin(),
        modifier.getQualityMax(),
        modifier.getModifierAtMinQuality(),
        modifier.getModifierAtMaxQuality());
  }
}
