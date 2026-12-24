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

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftingRecipe;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.PartQualityDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/** Reads what a caller asks a loadout to set. */
final class LoadoutRequests {

  private LoadoutRequests() {}

  /**
   * Reads the equipment of a save.
   *
   * @param request the save
   * @return the equipment asked for
   * @throws BadRequestException when a slot, or a recipe position of one slot, is named twice
   * @throws LoadoutRefusedException when a quality names no recipe position
   */
  static @NotNull LoadoutEquipment equipment(@NotNull LoadoutEquipmentRequest request) {
    return LoadoutEquipment.of(
        request.entries().stream().map(LoadoutRequests::entry).toList(),
        request.assignments().stream().map(LoadoutRequests::assignment).toList(),
        request.paintItemId());
  }

  /**
   * Reads one weapon assignment.
   *
   * @param request the slot and who fires it
   * @return the assignment
   */
  static @NotNull SlotAssignment assignment(@NotNull SlotAssignmentDto request) {
    return new SlotAssignment(request.slot(), request.assignment());
  }

  /**
   * Reads one slot.
   *
   * @param request the slot with its part
   * @return the entry
   * @throws BadRequestException when two qualities name the same position
   * @throws LoadoutRefusedException when a quality names no recipe position
   */
  static @NotNull SlotEntry entry(@NotNull SlotEntryRequest request) {
    List<PartQualityDto> qualities = request.qualities();
    boolean stated =
        request.acquisition() != null
            || request.blueprintGuid() != null
            || (qualities != null && !qualities.isEmpty());
    if (request.itemId() == null && !stated) {
      return new SlotEntry(request.slot(), null, null);
    }
    return new SlotEntry(
        request.slot(),
        request.itemId(),
        new Provenance(
            request.acquisition() == null ? Acquisition.UNKNOWN : request.acquisition(),
            request.blueprintGuid(),
            qualities == null ? Map.of() : byPosition(request.slot(), qualities)));
  }

  /**
   * Collects the qualities that differ from the default one.
   *
   * @param slot the slot
   * @param qualities its qualities
   * @return the qualities by recipe position
   * @throws BadRequestException when two name the same position
   * @throws LoadoutRefusedException when one names no recipe position
   */
  private static @NotNull Map<BlueprintRecipePosition, Integer> byPosition(
      @NotNull String slot, @NotNull List<PartQualityDto> qualities) {
    Map<BlueprintRecipePosition, Integer> byPosition = new LinkedHashMap<>();
    for (PartQualityDto quality : qualities) {
      BlueprintRecipePosition position = quality.position().toPosition();
      if (position == null) {
        throw new LoadoutRefusedException(
            LoadoutProblemCode.LOADOUT_QUALITY_NOT_ALLOWED, List.of(slot));
      }
      if (byPosition.put(position, quality.quality()) != null) {
        throw new BadRequestException("error.loadout.quality_twice");
      }
    }
    byPosition.values().removeIf(quality -> quality == CraftingRecipe.DEFAULT_QUALITY);
    return Collections.unmodifiableMap(byPosition);
  }
}
