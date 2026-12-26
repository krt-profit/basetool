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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A recipe of the current catalogue that crafts an item, as far as a stored quality names it.
 *
 * @param blueprintId the blueprint
 * @param blueprintGuid its P4K GUID
 * @param name the name of what it crafts, or {@code null} when the catalogue states none
 * @param qualitySlots the recipe positions a quality can be stated for, in recipe order; empty for
 *     a recipe with a real choice between ingredients, whose branch a stored quality would not name
 */
public record CraftingRecipe(
    @NotNull UUID blueprintId,
    @NotNull UUID blueprintGuid,
    @Nullable String name,
    @NotNull @Unmodifiable List<QualitySlot> qualitySlots) {

  /** The quality of a position nothing is stated for (REQ-INV-074). */
  public static final int DEFAULT_QUALITY = 500;

  /** The highest quality. */
  public static final int MAX_QUALITY = 1000;

  /**
   * Copies the positions.
   *
   * @param blueprintId the blueprint
   * @param blueprintGuid its P4K GUID
   * @param name the name of what it crafts
   * @param qualitySlots the recipe positions a quality can be stated for
   */
  public CraftingRecipe {
    qualitySlots = List.copyOf(qualitySlots);
  }

  /**
   * Returns the positions of the {@link #qualitySlots}.
   *
   * @return the recipe positions a quality can be stated for
   */
  public @NotNull @Unmodifiable Set<BlueprintRecipePosition> qualityPositions() {
    return qualitySlots.stream().map(QualitySlot::position).collect(Collectors.toUnmodifiableSet());
  }
}
