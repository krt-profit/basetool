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
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The quality of one recipe position of a part (REQ-LOADOUT-034). It names neither the blueprint
 * nor how the owner got the part.
 *
 * @param slot the path of the slot
 * @param name the name of the ingredient slot, or {@code null} without one
 * @param number its place in the recipe, from 1
 * @param numbered whether another position of the recipe has the same name
 * @param quality the quality
 */
public record SlotQualityDto(
    @NotNull String slot, @Nullable String name, int number, boolean numbered, int quality) {

  /**
   * Lists the qualities that count.
   *
   * @param slots the slots of a loadout
   * @param recipes the recipes of its crafted parts
   * @return the qualities in the order of the slots and of their recipes
   */
  static @NotNull @Unmodifiable List<SlotQualityDto> listOf(
      @NotNull List<ResolvedSlotDto> slots, @NotNull List<PartRecipeDto> recipes) {
    Map<UUID, PartRecipeDto> byBlueprint =
        recipes.stream()
            .collect(
                Collectors.toMap(
                    PartRecipeDto::blueprintGuid, Function.identity(), (one, _) -> one));
    List<SlotQualityDto> qualities = new ArrayList<>();
    for (ResolvedSlotDto slot : slots) {
      ResolvedEntryDto entry = slot.entry();
      if (entry != null && !entry.stale() && entry.blueprintGuid() != null) {
        PartRecipeDto recipe = byBlueprint.get(entry.blueprintGuid());
        if (recipe != null) {
          qualities.addAll(ofPart(slot.path(), entry.qualities(), recipe.qualities()));
        }
      }
    }
    return List.copyOf(qualities);
  }

  private static @NotNull List<SlotQualityDto> ofPart(
      @NotNull String slot,
      @NotNull List<ResolvedQualityDto> stated,
      @NotNull List<RecipeQualityDto> positions) {
    Map<BlueprintRecipePositionDto, Integer> byPosition =
        stated.stream()
            .filter(quality -> !quality.stale())
            .collect(
                Collectors.toMap(
                    ResolvedQualityDto::position, ResolvedQualityDto::quality, (one, _) -> one));
    List<SlotQualityDto> qualities = new ArrayList<>();
    for (int index = 0; index < positions.size(); index++) {
      RecipeQualityDto position = positions.get(index);
      Integer quality = byPosition.get(position.position());
      if (quality != null) {
        boolean numbered =
            positions.stream()
                    .filter(other -> Objects.equals(other.name(), position.name()))
                    .count()
                > 1;
        qualities.add(new SlotQualityDto(slot, position.name(), index + 1, numbered, quality));
      }
    }
    return qualities;
  }
}
