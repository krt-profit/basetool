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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSlotTrailReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadoutReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotName;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotStep;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Lists the slots down to slots of a member's loadouts, named as the slot table names them. */
@Service
@RequiredArgsConstructor
class MemberSlotTrails implements LoadoutSlotTrailReader {

  private final HeldLoadoutRepository held;
  private final HeldLoadoutContents contents;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull @Unmodifiable Map<UUID, Map<String, List<SlotStep>>> of(
      @NotNull UUID memberId, @NotNull Map<UUID, Set<String>> paths) {
    if (paths.size() > MemberLoadoutReader.MAX_LOADOUTS) {
      throw new IllegalArgumentException(
          "One read names slots of at most " + MemberLoadoutReader.MAX_LOADOUTS + " loadouts");
    }
    List<HeldLoadout> loadouts =
        paths.isEmpty() ? List.of() : held.findByIds(memberId, paths.keySet());
    if (loadouts.isEmpty()) {
      return Map.of();
    }
    HeldLoadoutContents.Contents read = contents.read(loadouts);
    Map<UUID, Map<String, List<SlotStep>>> trails = new HashMap<>();
    for (HeldLoadout loadout : loadouts) {
      read.resolve(loadout)
          .ifPresent(resolved ->
              trails.put(
                  loadout.id(), trails(resolved, paths.getOrDefault(loadout.id(), Set.of()))));
    }
    return Collections.unmodifiableMap(trails);
  }

  private static @NotNull @Unmodifiable Map<String, List<SlotStep>> trails(
      @NotNull ResolvedLoadout resolved, @NotNull Set<String> paths) {
    Map<String, List<SlotStep>> byKey = byKey(resolved);
    Map<String, List<SlotStep>> trails = new HashMap<>();
    for (String path : paths) {
      List<SlotStep> trail = byKey.get(SlotEntry.key(path));
      if (trail != null) {
        trails.put(path, trail);
      }
    }
    return Collections.unmodifiableMap(trails);
  }

  private static @NotNull Map<String, List<SlotStep>> byKey(@NotNull ResolvedLoadout resolved) {
    List<ListedSlot> listed = ListedSlot.of(resolved);
    List<SlotName> names = SlotNaming.of(listed);
    Map<String, List<SlotStep>> byKey = new HashMap<>();
    for (int index = 0; index < listed.size(); index++) {
      ListedSlot slot = listed.get(index);
      List<SlotStep> trail =
          slot.parentPath() == null
              ? new ArrayList<>()
              : new ArrayList<>(byKey.getOrDefault(SlotEntry.key(slot.parentPath()), List.of()));
      LoadoutPartDto part = LoadoutPartDto.ofNullable(slot.slot().item());
      trail.add(
          new SlotStep(slot.slot().path(), names.get(index), part == null ? null : part.subType()));
      byKey.putIfAbsent(SlotEntry.key(slot.slot().path()), List.copyOf(trail));
    }
    return byKey;
  }
}
