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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemName;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Reads what the items of loadouts are called, so a kept state can still name one the catalogue no
 * longer holds (REQ-LOADOUT-019).
 */
@Component
@RequiredArgsConstructor
class LoadoutItemNames {

  private final GameItemRepository items;

  /**
   * Reads the names of everything some loadouts set, with one query at most.
   *
   * @param equipment what the loadouts set
   * @return the names of the parts and paints, by item
   */
  @NotNull
  @Unmodifiable
  Map<UUID, ItemName> of(@NotNull Collection<LoadoutEquipment> equipment) {
    Set<UUID> named =
        equipment.stream()
            .flatMap(sets -> sets.itemIds().stream())
            .collect(Collectors.toUnmodifiableSet());
    return named.isEmpty()
        ? Map.of()
        : items.findNames(named).stream()
            .collect(Collectors.toUnmodifiableMap(ItemName::id, Function.identity()));
  }

  /**
   * Picks the names of one loadout's items.
   *
   * @param sets what the loadout sets
   * @param names the names by item
   * @return the names of its parts and its paint, by item id
   */
  static @NotNull @Unmodifiable List<ItemName> named(
      @NotNull LoadoutEquipment sets, @NotNull Map<UUID, ItemName> names) {
    return sets.itemIds().stream().sorted().map(names::get).filter(Objects::nonNull).toList();
  }
}
