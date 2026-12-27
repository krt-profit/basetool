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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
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
 * @param assignments who fires the top mounts the member assigned, by {@link SlotAssignment#key()}
 * @param paintItemId the paint, or {@code null} for the factory one
 */
record LoadoutEquipment(
    @NotNull @Unmodifiable Map<String, SlotEntry> entries,
    @NotNull @Unmodifiable Map<String, SlotAssignment> assignments,
    @Nullable UUID paintItemId) {

  /** Sets nothing, which is the default loadout. */
  static final LoadoutEquipment NONE = new LoadoutEquipment(Map.of(), Map.of(), null);

  /**
   * Copies the settings.
   *
   * @param entries the slots the member set
   * @param assignments who fires the assigned top mounts
   * @param paintItemId the paint
   */
  LoadoutEquipment {
    entries = Collections.unmodifiableMap(new TreeMap<>(entries));
    assignments = Collections.unmodifiableMap(new TreeMap<>(assignments));
  }

  /**
   * Collects some settings.
   *
   * @param entries the entries, in any order
   * @param assignments the weapon assignments, in any order
   * @param paintItemId the paint, or {@code null} for the factory one
   * @return the equipment
   * @throws LoadoutRefusedException when two entries or two assignments name the same slot
   */
  static @NotNull LoadoutEquipment of(
      @NotNull Collection<SlotEntry> entries,
      @NotNull Collection<SlotAssignment> assignments,
      @Nullable UUID paintItemId) {
    return new LoadoutEquipment(byKey(entries), byKey(assignments), paintItemId);
  }

  /**
   * Replaces the entries.
   *
   * @param replacement the new entries by key
   * @return the equipment with them
   */
  @NotNull
  LoadoutEquipment withEntries(@NotNull Map<String, SlotEntry> replacement) {
    return new LoadoutEquipment(replacement, assignments, paintItemId);
  }

  /**
   * Forgets how the parts were obtained and crafted.
   *
   * @return the equipment with every part as if nothing were stated about it
   */
  @NotNull
  LoadoutEquipment withoutProvenance() {
    Map<String, SlotEntry> bare = new TreeMap<>();
    entries.forEach((key, entry) ->
        bare.put(key, entry.provenance() == null ? entry : entry.with(Provenance.UNKNOWN)));
    return withEntries(bare);
  }

  private static <T extends SlotSetting<T>> @NotNull Map<String, T> byKey(
      @NotNull Collection<T> settings) {
    Map<String, T> byKey = new TreeMap<>();
    LoadoutRefusals refusals = new LoadoutRefusals();
    for (T setting : settings) {
      if (byKey.put(setting.key(), setting) != null) {
        refusals.add(LoadoutProblemCode.LOADOUT_SLOT_NAMED_TWICE, setting.slot());
      }
    }
    refusals.throwIfAny();
    return byKey;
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
