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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Reads the applied corrections of listed recipes for blueprint product pages. */
public interface BlueprintCorrectionReader {

  /**
   * Returns corrected recipes ordered by local id.
   *
   * @param outputs the requested produced-item GUIDs
   * @param names exact output names of the requested products without a produced-item GUID
   * @return the candidate recipes with markers
   */
  @NotNull
  @Unmodifiable
  List<CorrectedRecipe> correctedRecipes(@NotNull Set<UUID> outputs, @NotNull Set<String> names);

  /**
   * A corrected variant and its product identity.
   *
   * @param producedItemGuid the produced item's GUID, or null for a name key
   * @param outputName the product name for the fallback key
   * @param markers the recipe's markers, each carrying the local recipe id
   */
  record CorrectedRecipe(
      @Nullable UUID producedItemGuid,
      @NotNull String outputName,
      @NotNull @Unmodifiable List<CatalogueCorrectionMarkerDto> markers) {}
}
