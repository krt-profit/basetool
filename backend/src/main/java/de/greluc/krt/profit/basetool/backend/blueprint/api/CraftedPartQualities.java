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
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A crafted part and the qualities of its ingredients.
 *
 * @param itemId the crafted item
 * @param blueprintGuid the P4K GUID of the blueprint, or {@code null} for the only one of the item
 * @param qualities the qualities by recipe position; a position without one takes {@link
 *     CraftingRecipe#DEFAULT_QUALITY}
 */
public record CraftedPartQualities(
    @NotNull UUID itemId,
    @Nullable UUID blueprintGuid,
    @NotNull @Unmodifiable Map<BlueprintRecipePosition, Integer> qualities) {

  /**
   * Copies the qualities.
   *
   * @param itemId the crafted item
   * @param blueprintGuid the blueprint
   * @param qualities the qualities
   */
  public CraftedPartQualities {
    qualities = Map.copyOf(qualities);
  }
}
