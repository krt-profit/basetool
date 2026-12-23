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

import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Everything a loadout sets on its ship, which one counter guards (REQ-LOADOUT-015).
 *
 * @param entries the slots the member set, by {@link SlotEntry#key()}
 * @param paintItemId the paint, or {@code null} for the factory one
 */
record LoadoutEquipment(
    @NotNull @Unmodifiable Map<String, SlotEntry> entries, @Nullable UUID paintItemId) {

  /** What a loadout sets that follows the default loadout throughout. */
  static final LoadoutEquipment NONE = new LoadoutEquipment(Map.of(), null);

  /**
   * Copies the entries.
   *
   * @param entries the slots the member set
   * @param paintItemId the paint
   */
  LoadoutEquipment {
    entries = Collections.unmodifiableMap(new TreeMap<>(entries));
  }

  /**
   * Collects some entries.
   *
   * @param entries the entries, in any order
   * @param paintItemId the paint, or {@code null} for the factory one
   * @return the equipment
   * @throws BadRequestException when two entries name the same slot
   */
  static @NotNull LoadoutEquipment of(
      @NotNull Collection<SlotEntry> entries, @Nullable UUID paintItemId) {
    Map<String, SlotEntry> byKey = new TreeMap<>();
    for (SlotEntry entry : entries) {
      if (byKey.put(entry.key(), entry) != null) {
        throw new BadRequestException("error.loadout.slot_twice");
      }
    }
    return new LoadoutEquipment(byKey, paintItemId);
  }

  /**
   * Lists the parts of the slots.
   *
   * @param counted tells which entries count
   * @return the parts, without the paint
   */
  @NotNull
  @Unmodifiable
  Set<UUID> parts(@NotNull Predicate<SlotEntry> counted) {
    return entries.values().stream()
        .filter(counted)
        .map(SlotEntry::itemId)
        .filter(Objects::nonNull)
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Lists every item the equipment names.
   *
   * @return the parts and the paint
   */
  @NotNull
  @Unmodifiable
  Set<UUID> itemIds() {
    Set<UUID> items = new HashSet<>(parts(_ -> true));
    if (paintItemId != null) {
      items.add(paintItemId);
    }
    return Set.copyOf(items);
  }
}
