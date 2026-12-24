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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedSlotDto;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * Derives the names of slots from their kind and the position words in their port names
 * (REQ-LOADOUT-030). Both word lists stand in the message bundles.
 */
@Component
@RequiredArgsConstructor
class SlotNames {

  private static final Set<String> POSITIONS =
      Set.of(
          "nose", "wing", "side", "left", "right", "top", "upper", "bottom", "lower", "front",
          "rear", "aft", "outer", "inner", "center");

  /** Splits a port name at everything but letters and at a change to upper case. */
  private static final Pattern WORD_BREAK = Pattern.compile("[^A-Za-z]+|(?<=[a-z])(?=[A-Z])");

  private static final char PATH_SEPARATOR = '/';
  private static final String KIND = "loadout.slot.kind.";
  private static final String POSITION = "loadout.slot.position.";
  private static final String TORPEDO = "torpedo";
  private static final String REMOTE = "remote";
  private static final String POINT_DEFENCE_TURRET = "PDCTurret";

  private final MessageSource messages;

  /**
   * The name of one slot.
   *
   * @param words the word of its kind with its position words
   * @param number its number among the slots of the same name under one parent, 0 for the only one
   */
  record SlotName(@NotNull String words, int number) {

    /**
     * Returns the name with its number.
     *
     * @return the text the page shows
     */
    @NotNull
    String text() {
      return number == 0 ? words : words + " " + number;
    }
  }

  /**
   * Names the slots of a loadout; no two under one parent share a name.
   *
   * @param slots the listed slots in game order
   * @param locale the page's language
   * @return the names in the order of the slots
   */
  @NotNull
  @Unmodifiable
  List<SlotName> of(@NotNull List<ResolvedSlotDto> slots, @NotNull Locale locale) {
    List<Sibling> siblings =
        slots.stream().map(slot -> new Sibling(slot.parentPath(), words(slot, locale))).toList();
    Map<Sibling, Long> shared =
        siblings.stream().collect(Collectors.groupingBy(name -> name, Collectors.counting()));
    Map<Sibling, Integer> numbered = new HashMap<>();
    List<SlotName> names = new ArrayList<>();
    for (Sibling name : siblings) {
      int number = shared.get(name) == 1 ? 0 : numbered.merge(name, 1, Integer::sum);
      names.add(new SlotName(name.words(), number));
    }
    return List.copyOf(names);
  }

  /**
   * Returns the word of a kind.
   *
   * @param kind the kind
   * @param locale the page's language
   * @return its word
   */
  @NotNull
  String kind(@NotNull LoadoutSlotKind kind, @NotNull Locale locale) {
    return word(KIND + kind.name(), locale);
  }

  private @NotNull String words(@NotNull ResolvedSlotDto slot, @NotNull Locale locale) {
    String port = slot.path().substring(slot.path().lastIndexOf(PATH_SEPARATOR) + 1);
    List<String> tokens =
        Arrays.stream(WORD_BREAK.split(port)).map(word -> word.toLowerCase(Locale.ROOT)).toList();
    StringBuilder name = new StringBuilder(slotWord(slot, tokens, locale));
    tokens.stream()
        .filter(POSITIONS::contains)
        .distinct()
        .forEach(position -> name.append(' ').append(word(POSITION + position, locale)));
    return name.toString();
  }

  private @NotNull String slotWord(
      @NotNull ResolvedSlotDto slot, @NotNull List<String> tokens, @NotNull Locale locale) {
    LoadoutPartDto part = slot.part();
    return switch (slot.kind()) {
      case TURRET, TURRET_BASE -> {
        if (part != null && POINT_DEFENCE_TURRET.equals(part.subType())) {
          yield word(KIND + "pointDefence", locale);
        }
        yield tokens.contains(REMOTE)
            ? word(KIND + "remoteTurret", locale)
            : kind(slot.kind(), locale);
      }
      case MISSILE_LAUNCHER ->
          tokens.contains(TORPEDO) ? word(KIND + "torpedoBay", locale) : kind(slot.kind(), locale);
      case WEAPON_GUN,
          UTILITY_TURRET,
          TRACTOR_BEAM,
          WEAPON_MINING,
          MINING_MODIFIER,
          SALVAGE_HEAD,
          SALVAGE_MODIFIER,
          EMP,
          QUANTUM_INTERDICTION_GENERATOR,
          GROUND_VEHICLE_MISSILE_LAUNCHER,
          BOMB_LAUNCHER,
          MISSILE,
          BOMB,
          SHIELD,
          POWER_PLANT,
          COOLER,
          QUANTUM_DRIVE,
          JUMP_DRIVE,
          FLIGHT_CONTROLLER,
          RADAR,
          LIFE_SUPPORT_GENERATOR,
          MODULE ->
          kind(slot.kind(), locale);
    };
  }

  private @NotNull String word(@NotNull String key, @NotNull Locale locale) {
    return messages.getMessage(key, null, locale);
  }

  /**
   * What makes two slots share a name.
   *
   * @param parentPath the path of the slot above, or {@code null}
   * @param words the name without a number
   */
  private record Sibling(@Nullable String parentPath, String words) {}
}
