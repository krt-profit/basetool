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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemName;
import de.greluc.krt.profit.basetool.backend.hangar.api.LeftOutPart;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A captured loadout beside the items the catalogue still holds (REQ-LOADOUT-019).
 *
 * @param kept the captured loadout
 * @param held the items that still exist, those of other loadouts included
 */
record KeptParts(@NotNull LoadoutMemento.Kept kept, @NotNull @Unmodifiable Set<UUID> held) {

  /**
   * Tells what the loadout sets without the lost items.
   *
   * @return its entries, its weapon assignments and its paint
   */
  @NotNull
  LoadoutEquipment sets() {
    UUID paint = kept.paintItemId();
    return LoadoutEquipment.of(
        LoadoutRequests.entries(
            kept.entries().stream().filter(entry -> !isLost(entry.itemId())).toList()),
        kept.assignments().stream().map(LoadoutRequests::assignment).toList(),
        isLost(paint) ? null : paint);
  }

  /**
   * Names the lost items.
   *
   * @param loadoutId the loadout that got the other ones back
   * @return the lost paint and the lost part of each slot
   */
  @NotNull
  @Unmodifiable
  List<LeftOutPart> leftOut(@NotNull UUID loadoutId) {
    Map<UUID, ItemName> names =
        kept.itemNames().stream()
            .collect(Collectors.toMap(ItemName::id, Function.identity(), (first, _) -> first));
    List<LeftOutPart> lost = new ArrayList<>();
    if (isLost(kept.paintItemId())) {
      lost.add(leftOut(loadoutId, null, names.get(kept.paintItemId())));
    }
    for (SlotEntryRequest entry : kept.entries()) {
      if (isLost(entry.itemId())) {
        lost.add(leftOut(loadoutId, entry.slot(), names.get(entry.itemId())));
      }
    }
    return List.copyOf(lost);
  }

  private @NotNull LeftOutPart leftOut(
      @NotNull UUID loadoutId, @Nullable String slot, @Nullable ItemName item) {
    return new LeftOutPart(
        loadoutId,
        kept.name(),
        slot,
        item == null ? null : item.name(),
        item == null ? null : item.nameDe());
  }

  private boolean isLost(@Nullable UUID itemId) {
    return itemId != null && !held.contains(itemId);
  }
}
