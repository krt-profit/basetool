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

import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The values of a recipe and of dismantle returns that one origin attests (REQ-P4K-085): those only
 * the P4K writes on a recipe it owns, as nested lists in recipe order for the value digest. The
 * names, stat keys, labels and links the SC Wiki may fill (REQ-P4K-027) are left out, so a filled
 * gap keeps the attestation and a changed P4K value removes it.
 */
final class P4kRecipeOriginValues {

  /** Non-instantiable holder of functions. */
  private P4kRecipeOriginValues() {}

  /**
   * Returns the attested values of a recipe: the required group count, the recipe-wide modifiers
   * and per group its key, whether it is optional, its required count, its modifiers and its lines.
   *
   * @param recipe the recipe, or {@code null}
   * @return the values, or {@code null} for no recipe
   */
  @Nullable
  static List<Object> of(@Nullable P4kBlueprintRecipe recipe) {
    if (recipe == null) {
      return null;
    }
    return Arrays.asList(
        recipe.requiredGroupCount(),
        recipe.recipeModifiers().stream().map(P4kRecipeOriginValues::modifier).toList(),
        recipe.groups().stream().map(P4kRecipeOriginValues::group).toList());
  }

  /**
   * Returns the attested values of dismantle returns: per line its resource GUID and its quantity.
   *
   * @param returns the returns, or {@code null}
   * @return the values, or {@code null} for no returns
   */
  @Nullable
  static List<Object> ofReturns(@Nullable List<P4kBlueprintRecipe.Return> returns) {
    if (returns == null) {
      return null;
    }
    return returns.stream()
        .<Object>map(line -> Arrays.asList(line.resourceGuid(), line.quantityScu()))
        .toList();
  }

  /**
   * Returns the attested values of one requirement group.
   *
   * @param group the group
   * @return its key, whether it is optional, its required count, its modifiers and its lines
   */
  @NotNull
  private static List<Object> group(@NotNull P4kBlueprintRecipe.Group group) {
    return Arrays.asList(
        group.key(),
        group.optional(),
        group.requiredCount(),
        group.modifiers().stream().map(P4kRecipeOriginValues::modifier).toList(),
        group.lines().stream().map(P4kRecipeOriginValues::line).toList());
  }

  /**
   * Returns the attested values of one modifier, without the stat key and the label.
   *
   * @param modifier the modifier
   * @return its stat GUID, value kind, quality bounds, values at the bounds and segments
   */
  @NotNull
  private static List<Object> modifier(@NotNull P4kBlueprintRecipe.Modifier modifier) {
    return Arrays.asList(
        modifier.propertyGuid(),
        modifier.valueKind(),
        modifier.qualityMin(),
        modifier.qualityMax(),
        modifier.atMin(),
        modifier.atMax(),
        modifier.segments().stream()
            .<Object>map(segment ->
                Arrays.asList(
                    segment.qualityMin(), segment.qualityMax(), segment.atStart(), segment.atEnd()))
            .toList());
  }

  /**
   * Returns the attested values of one cost line, without the material, the item and the name.
   *
   * @param line the line
   * @return its kind, its GUIDs, its quantities and its minimum quality
   */
  @NotNull
  private static List<Object> line(@NotNull P4kBlueprintRecipe.Line line) {
    return Arrays.asList(
        line.kind(),
        line.resourceGuid(),
        line.itemGuid(),
        line.quantityScu(),
        line.quantityUnits(),
        line.minQuality());
  }
}
