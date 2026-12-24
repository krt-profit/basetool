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

import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The position of a recipe cost in the wire shape of the p4kx formula contract ("Quality key"):
 * together with the blueprint it keys a crafting quality (REQ-P4K-027).
 *
 * @param tierIndex the original zero-based tier index
 * @param slotPath the steps from the tier down: a {@code mandatory} or {@code optional} first step,
 *     then one {@code option} step per nested option
 */
public record BlueprintRecipePositionDto(
    int tierIndex, @NotNull @Unmodifiable List<BlueprintSlotStepDto> slotPath) {

  /**
   * Copies the path.
   *
   * @param tierIndex the tier
   * @param slotPath the steps
   */
  public BlueprintRecipePositionDto {
    slotPath = List.copyOf(slotPath);
  }

  /**
   * Writes a stored position as its slot path.
   *
   * @param position the stored position
   * @return the position in wire shape
   */
  @NotNull
  public static BlueprintRecipePositionDto of(@NotNull BlueprintRecipePosition position) {
    List<BlueprintSlotStepDto> path = new ArrayList<>(position.optionPath().size() + 1);
    path.add(
        switch (position.root()) {
          case MANDATORY -> new BlueprintSlotStepDto(BlueprintSlotStepType.MANDATORY, null);
          case OPTIONAL ->
              new BlueprintSlotStepDto(BlueprintSlotStepType.OPTIONAL, position.rootIndex());
        });
    position
        .optionPath()
        .forEach(index -> path.add(new BlueprintSlotStepDto(BlueprintSlotStepType.OPTION, index)));
    return new BlueprintRecipePositionDto(position.tierIndex(), path);
  }

  /**
   * Reads the slot path back as a stored position.
   *
   * @return the position; {@code null} when a step has no type, the path does not start with one
   *     {@code mandatory} step without an index or one {@code optional} step with one, or a later
   *     step is no {@code option} step with an index
   */
  @Nullable
  public BlueprintRecipePosition toPosition() {
    if (slotPath.isEmpty()) {
      return null;
    }
    BlueprintSlotStepDto first = slotPath.getFirst();
    BlueprintCostRoot root =
        switch (first.type()) {
          case null -> null;
          case MANDATORY -> first.index() == null ? BlueprintCostRoot.MANDATORY : null;
          case OPTIONAL -> first.index() != null ? BlueprintCostRoot.OPTIONAL : null;
          case OPTION -> null;
        };
    if (root == null) {
      return null;
    }
    List<Integer> options = new ArrayList<>(slotPath.size() - 1);
    for (BlueprintSlotStepDto step : slotPath.subList(1, slotPath.size())) {
      Integer index = step.index();
      if (step.type() != BlueprintSlotStepType.OPTION || index == null) {
        return null;
      }
      options.add(index);
    }
    return new BlueprintRecipePosition(tierIndex, root, first.index(), options);
  }
}
