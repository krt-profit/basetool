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
import de.greluc.krt.profit.basetool.backend.blueprint.api.RecipeQualityRequest;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One slot a save sets (REQ-LOADOUT-003).
 *
 * @param slot the slot's path, the port names from the ship down joined with {@code /}, compared
 *     ignoring case
 * @param itemId the part, or {@code null} to leave the slot explicitly empty
 * @param acquisition how the member got the part, or {@code null} when not stated; an empty slot
 *     takes none
 * @param blueprintGuid the P4K GUID of the blueprint a crafted part was made from; {@code null}
 *     lets the server name it when the part has only one
 * @param qualities the qualities of a crafted part per recipe position, or {@code null} for none; a
 *     500 is not stored
 */
public record SlotEntryRequest(
    @NotBlank @Size(max = SlotEntry.MAX_PATH) String slot,
    @Nullable UUID itemId,
    @Nullable Acquisition acquisition,
    @Nullable UUID blueprintGuid,
    @Nullable @Size(max = SlotEntryRequest.MAX_QUALITIES)
        List<@jakarta.validation.constraints.NotNull @Valid PartQualityDto> qualities) {

  /** The most qualities one slot takes; no recipe has as many positions. */
  static final int MAX_QUALITIES = RecipeQualityRequest.MAX_ENTRIES;

  /**
   * Returns the request that asks for an entry as it is.
   *
   * @param entry the entry
   * @return the request whose {@link #entry()} equals it
   */
  static @NotNull SlotEntryRequest of(@NotNull SlotEntry entry) {
    SlotEntryDto stored = SlotEntryDto.of(entry);
    return new SlotEntryRequest(
        stored.slot(),
        stored.itemId(),
        stored.acquisition(),
        stored.blueprintGuid(),
        stored.qualities());
  }

  /**
   * Returns the entry asked for.
   *
   * @return the entry
   * @throws BadRequestException when two qualities name the same position
   * @throws LoadoutRefusedException when a quality names no recipe position
   */
  @NotNull
  SlotEntry entry() {
    boolean stated =
        acquisition != null || blueprintGuid != null || (qualities != null && !qualities.isEmpty());
    if (itemId == null && !stated) {
      return new SlotEntry(slot, null, null);
    }
    return new SlotEntry(
        slot,
        itemId,
        new Provenance(
            acquisition == null ? Acquisition.UNKNOWN : acquisition,
            blueprintGuid,
            qualitiesByPosition()));
  }

  /**
   * Collects the qualities that differ from the default one.
   *
   * @return the qualities by recipe position
   * @throws BadRequestException when two name the same position
   * @throws LoadoutRefusedException when one names no recipe position
   */
  private @NotNull Map<BlueprintRecipePosition, Integer> qualitiesByPosition() {
    if (qualities == null) {
      return Map.of();
    }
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
