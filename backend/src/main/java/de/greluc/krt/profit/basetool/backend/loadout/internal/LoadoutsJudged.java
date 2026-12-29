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

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a catalogue change judged before it commits.
 *
 * @param equipmentVersions the equipment counter each loadout was judged at, by loadout
 * @param itemIds the items the change concerned, or {@code null} when it concerned every loadout
 */
record LoadoutsJudged(
    @NotNull @Unmodifiable Map<UUID, Long> equipmentVersions,
    @Nullable @Unmodifiable Set<UUID> itemIds) {

  /**
   * Copies the collections.
   *
   * @param equipmentVersions the counters
   * @param itemIds the items, or {@code null}
   */
  LoadoutsJudged {
    equipmentVersions = Map.copyOf(equipmentVersions);
    itemIds = itemIds == null ? null : Set.copyOf(itemIds);
  }

  /**
   * Takes the counters out of the conditions of every loadout.
   *
   * @param loadouts the conditions
   * @return what was judged
   */
  static @NotNull LoadoutsJudged all(@NotNull Collection<LoadoutCondition> loadouts) {
    return new LoadoutsJudged(
        loadouts.stream()
            .collect(
                Collectors.toUnmodifiableMap(
                    LoadoutCondition::loadoutId, LoadoutCondition::equipmentVersion)),
        null);
  }

  /**
   * Takes the counters of the loadouts that hold some items.
   *
   * @param itemIds the items
   * @param loadouts the loadouts that hold one of them
   * @return what was judged
   */
  static @NotNull LoadoutsJudged naming(
      @NotNull Set<UUID> itemIds, @NotNull Collection<LoadoutHeader> loadouts) {
    return new LoadoutsJudged(
        loadouts.stream()
            .collect(
                Collectors.toUnmodifiableMap(
                    LoadoutHeader::loadoutId, LoadoutHeader::equipmentVersion)),
        itemIds);
  }
}
