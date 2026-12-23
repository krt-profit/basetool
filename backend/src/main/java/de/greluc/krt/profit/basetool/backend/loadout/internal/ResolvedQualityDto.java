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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePositionDto;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * A stored quality of a crafted part, against the current Build.
 *
 * @param position the recipe position
 * @param quality the quality there
 * @param stale whether its blueprint or position is gone, so it does not count (REQ-LOADOUT-017)
 */
public record ResolvedQualityDto(
    @NotNull BlueprintRecipePositionDto position, int quality, boolean stale) {

  /**
   * Lists the qualities of a crafted part.
   *
   * @param crafted the part against its recipe
   * @return the counting ones, then the flagged ones
   */
  static @NotNull List<ResolvedQualityDto> listOf(@NotNull CraftedPart crafted) {
    List<ResolvedQualityDto> qualities = new ArrayList<>();
    crafted
        .counting()
        .forEach((position, quality) ->
            qualities.add(
                new ResolvedQualityDto(BlueprintRecipePositionDto.of(position), quality, false)));
    crafted
        .flagged()
        .forEach((position, quality) ->
            qualities.add(
                new ResolvedQualityDto(BlueprintRecipePositionDto.of(position), quality, true)));
    return qualities;
  }
}
