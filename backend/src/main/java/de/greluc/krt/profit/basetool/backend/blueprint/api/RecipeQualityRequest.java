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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePositionDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * The branch and the qualities a member chose in the recipe view (REQ-INV-074).
 *
 * @param chosenGroups the positions of the chosen option groups of a choose-n recipe and of the
 *     included optional groups
 * @param qualities one quality per recipe position; an omitted position is evaluated at Q500
 */
public record RecipeQualityRequest(
    @NotNull @Size(max = RecipeQualityRequest.MAX_ENTRIES)
        List<@Valid @NotNull BlueprintRecipePositionDto> chosenGroups,
    @NotNull @Size(max = RecipeQualityRequest.MAX_ENTRIES)
        List<@Valid @NotNull RecipeQualityEntry> qualities) {

  /** The most groups or qualities one request carries; a recipe has far fewer positions. */
  public static final int MAX_ENTRIES = 64;

  /**
   * Copies the lists.
   *
   * @param chosenGroups the chosen groups
   * @param qualities the qualities
   */
  public RecipeQualityRequest {
    chosenGroups = List.copyOf(chosenGroups);
    qualities = List.copyOf(qualities);
  }

  /**
   * The quality a member chose for one recipe position.
   *
   * @param position the recipe position
   * @param quality the quality, an integer from 0 to 1000
   */
  public record RecipeQualityEntry(
      @NotNull @Valid BlueprintRecipePositionDto position, double quality) {}
}
