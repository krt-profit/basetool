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
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitReason;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The member's entry on a slot, against the current Build.
 *
 * @param part the part the member set, or {@code null} for a slot left explicitly empty
 * @param stale whether the entry no longer holds, so the factory part stands in
 * @param retired whether its part is retired
 * @param verdict whether the slot takes the part
 * @param reasons every reason that holds against it
 * @param acquisition how the member got the part, or {@code null} for an empty slot
 * @param blueprintGuid the P4K GUID of the blueprint a crafted part was made from, or {@code null}
 * @param blueprintGone whether the current Build lacks that blueprint, so no quality counts
 * @param qualities the stored qualities, those that count first
 * @param blueprintOwned whether the reader owns the part's blueprint, or {@code null} when the
 *     catalogue knows none (REQ-LOADOUT-008)
 */
public record ResolvedEntryDto(
    @Nullable LoadoutPartDto part,
    boolean stale,
    boolean retired,
    @NotNull LoadoutFitVerdict verdict,
    @NotNull @Unmodifiable List<LoadoutFitReason> reasons,
    @Nullable Acquisition acquisition,
    @Nullable UUID blueprintGuid,
    boolean blueprintGone,
    @NotNull @Unmodifiable List<ResolvedQualityDto> qualities,
    @Nullable Boolean blueprintOwned) {

  /**
   * Copies the lists.
   *
   * @param part the part the member set
   * @param stale whether the entry no longer holds
   * @param retired whether its part is retired
   * @param verdict whether the slot takes the part
   * @param reasons every reason that holds against it
   * @param acquisition how the member got the part
   * @param blueprintGuid the blueprint of a crafted part
   * @param blueprintGone whether the current Build lacks it
   * @param qualities the stored qualities
   * @param blueprintOwned whether the reader owns the part's blueprint
   */
  public ResolvedEntryDto {
    reasons = List.copyOf(reasons);
    qualities = List.copyOf(qualities);
  }

  /**
   * Maps a judged entry.
   *
   * @param judged the entry with its verdict
   * @param item the facts of its part, or {@code null} for an empty slot
   * @param recipes the recipes that craft its part
   * @param blueprintOwned whether the reader owns the part's blueprint, or {@code null}
   * @return the DTO
   */
  static @NotNull ResolvedEntryDto of(
      @NotNull JudgedEntry judged,
      @Nullable LoadoutItem item,
      @NotNull List<CraftingRecipe> recipes,
      @Nullable Boolean blueprintOwned) {
    Provenance recorded = judged.entry().provenance();
    CraftedPart crafted = CraftedPart.of(recorded == null ? Provenance.UNKNOWN : recorded, recipes);
    return new ResolvedEntryDto(
        LoadoutPartDto.ofNullable(item),
        judged.stale(),
        judged.retired(),
        judged.fit().verdict(),
        judged.fit().reasons(),
        recorded == null ? null : recorded.acquisition(),
        recorded == null ? null : recorded.blueprintGuid(),
        crafted.blueprintGone(),
        ResolvedQualityDto.listOf(crafted),
        blueprintOwned);
  }
}
