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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;

/**
 * One element of the JSON list {@code ship_loadout_entry.qualities}.
 *
 * @param position the recipe position
 * @param quality the quality there
 */
public record StoredQuality(@NotNull BlueprintRecipePosition position, int quality) {

  /**
   * Lists qualities for storage.
   *
   * @param qualities the qualities by recipe position
   * @return the elements in the same order
   */
  static @NotNull List<StoredQuality> listOf(
      @NotNull Map<BlueprintRecipePosition, Integer> qualities) {
    return qualities.entrySet().stream()
        .map(quality -> new StoredQuality(quality.getKey(), quality.getValue()))
        .toList();
  }

  /**
   * Reads stored qualities.
   *
   * @param stored the elements
   * @return the qualities by recipe position in the same order
   */
  static @NotNull Map<BlueprintRecipePosition, Integer> mapOf(@NotNull List<StoredQuality> stored) {
    return stored.stream()
        .collect(
            Collectors.toMap(
                StoredQuality::position,
                StoredQuality::quality,
                (first, _) -> first,
                LinkedHashMap::new));
  }
}
