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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftingRecipe;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePositionDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;

/**
 * The quality of one recipe position of a crafted part (REQ-LOADOUT-007).
 *
 * @param position the recipe position
 * @param quality the quality, an integer from 0 to 1000; a position without one was made at 500
 */
public record PartQualityDto(
    @NotNull @Valid BlueprintRecipePositionDto position,
    @NotNull @Min(0) @Max(CraftingRecipe.MAX_QUALITY) Integer quality) {

  /**
   * Maps stored qualities.
   *
   * @param qualities the qualities by recipe position
   * @return the DTOs in the same order
   */
  public static @org.jetbrains.annotations.NotNull List<PartQualityDto> listOf(
      @org.jetbrains.annotations.NotNull Map<BlueprintRecipePosition, Integer> qualities) {
    return qualities.entrySet().stream()
        .map(quality ->
            new PartQualityDto(BlueprintRecipePositionDto.of(quality.getKey()), quality.getValue()))
        .toList();
  }
}
