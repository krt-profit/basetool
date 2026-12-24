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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotName;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPosition;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Derives the building blocks of slot names from kinds and port names (REQ-LOADOUT-030). */
final class SlotNaming {

  /** Splits a port name at everything but letters and at a change to upper case. */
  private static final Pattern WORD_BREAK = Pattern.compile("[^A-Za-z]+|(?<=[a-z])(?=[A-Z])");

  private static final Map<String, SlotPosition> POSITIONS =
      Arrays.stream(SlotPosition.values())
          .collect(
              Collectors.toUnmodifiableMap(
                  position -> position.name().toLowerCase(Locale.ROOT), Function.identity()));

  private SlotNaming() {}

  /**
   * Names the slots of a loadout; no two under one parent share a name.
   *
   * @param slots the listed slots in game order
   * @return the names in the order of the slots
   */
  static @NotNull @Unmodifiable List<SlotName> of(@NotNull List<ListedSlot> slots) {
    List<Sibling> siblings = slots.stream().map(SlotNaming::sibling).toList();
    Map<Sibling, Long> shared =
        siblings.stream()
            .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
    Map<Sibling, Integer> numbered = new HashMap<>();
    List<SlotName> names = new ArrayList<>(siblings.size());
    for (Sibling sibling : siblings) {
      Integer number =
          Objects.requireNonNull(shared.get(sibling)) == 1
              ? null
              : numbered.merge(sibling, 1, Integer::sum);
      names.add(new SlotName(sibling.kind(), sibling.positions(), number));
    }
    return List.copyOf(names);
  }

  private static @NotNull Sibling sibling(@NotNull ListedSlot listed) {
    String path = listed.slot().path();
    String port = path.substring(path.lastIndexOf(LoadoutPort.PATH_SEPARATOR) + 1);
    List<SlotPosition> positions =
        Arrays.stream(WORD_BREAK.split(port))
            .map(word -> POSITIONS.get(word.toLowerCase(Locale.ROOT)))
            .filter(Objects::nonNull)
            .distinct()
            .toList();
    return new Sibling(listed.parentPath(), listed.kind(), positions);
  }

  /**
   * What makes two slots share a name.
   *
   * @param parentPath the path of the slot above, or {@code null}
   * @param kind the equipment the slot takes
   * @param positions the position words
   */
  private record Sibling(
      @Nullable String parentPath,
      @NotNull LoadoutSlotKind kind,
      @NotNull List<SlotPosition> positions) {}
}
