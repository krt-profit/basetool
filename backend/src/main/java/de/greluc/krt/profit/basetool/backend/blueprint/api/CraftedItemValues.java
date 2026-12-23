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

package de.greluc.krt.profit.basetool.backend.blueprint.api;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** The values of a crafted item at given qualities, for other modules (REQ-INV-074). */
public interface CraftedItemValues {

  /**
   * Computes the values of the item a blueprint crafts, each with the assumptions it rests on
   * (REQ-LCALC-001).
   *
   * @param blueprintId the blueprint
   * @param request the branch and the qualities per recipe position; a position without one takes
   *     500
   * @return the values, or empty when the blueprint does not exist
   */
  @NotNull
  Optional<RecipeQualityResponse> atQualities(
      @NotNull UUID blueprintId, @NotNull RecipeQualityRequest request);

  /**
   * Evaluates the recipes of some crafted parts at their qualities, with a number of queries that
   * does not depend on how many there are. A quality on a position the recipe lacks does not count
   * (REQ-LOADOUT-017).
   *
   * @param parts the crafted parts
   * @return the effect by part; a part whose recipe the catalogue does not hold, or whose recipe is
   *     not named among several, is absent
   */
  @NotNull
  @Unmodifiable
  Map<CraftedPartQualities, QualityEffect> effectsOf(
      @NotNull Collection<CraftedPartQualities> parts);
}
