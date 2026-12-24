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
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLimits;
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
import org.jetbrains.annotations.Nullable;

/** Reads what a caller asks a loadout to set. */
final class LoadoutRequests {

  private LoadoutRequests() {}

  /**
   * Reads the equipment of a save.
   *
   * @param request the save
   * @return the equipment asked for
   * @throws LoadoutRefusedException when a slot is named twice or a quality is not allowed
   */
  static @NotNull LoadoutEquipment equipment(@NotNull LoadoutEquipmentRequest request) {
    return LoadoutEquipment.of(
        entries(request.entries()),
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
   * Reads some slots.
   *
   * @param requests the slots with their parts
   * @return the entries in the same order
   * @throws LoadoutRefusedException when a quality is out of its scale, or names no recipe position
   *     or one that is named already
   */
  static @NotNull List<SlotEntry> entries(@NotNull List<SlotEntryRequest> requests) {
    LoadoutRefusals refusals = new LoadoutRefusals();
    List<SlotEntry> entries = requests.stream().map(request -> entry(request, refusals)).toList();
    refusals.throwIfAny();
    return entries;
  }

  private static @NotNull SlotEntry entry(
      @NotNull SlotEntryRequest request, @NotNull LoadoutRefusals refusals) {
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
            qualities == null ? Map.of() : byPosition(request.slot(), qualities, refusals)));
  }

  /**
   * Collects the qualities that differ from the default one.
   *
   * @param slot the slot
   * @param qualities its qualities
   * @param refusals receives the slot when one of them is not allowed
   * @return the qualities by recipe position
   */
  private static @NotNull Map<BlueprintRecipePosition, Integer> byPosition(
      @NotNull String slot,
      @NotNull List<PartQualityDto> qualities,
      @NotNull LoadoutRefusals refusals) {
    if (qualities.size() > LoadoutLimits.MAX_QUALITIES) {
      refusals.add(LoadoutProblemCode.LOADOUT_QUALITY_NOT_ALLOWED, slot);
      return Map.of();
    }
    Map<BlueprintRecipePosition, Integer> byPosition = new LinkedHashMap<>();
    for (PartQualityDto quality : qualities) {
      BlueprintRecipePosition position = quality.position().toPosition();
      if (position == null
          || !onScale(quality.quality())
          || byPosition.put(position, quality.quality()) != null) {
        refusals.add(LoadoutProblemCode.LOADOUT_QUALITY_NOT_ALLOWED, slot);
      }
    }
    byPosition.values().removeIf(quality -> quality == CraftingRecipe.DEFAULT_QUALITY);
    return Collections.unmodifiableMap(byPosition);
  }

  private static boolean onScale(@Nullable Integer quality) {
    return quality != null && quality >= 0 && quality <= CraftingRecipe.MAX_QUALITY;
  }
}
