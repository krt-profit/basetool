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
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPosition;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotStep;
import java.util.Locale;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * Words the names of slots, whose building blocks and numbers the backend derives
 * (REQ-LOADOUT-030). Both word lists stand in the message bundles.
 */
@Component
@RequiredArgsConstructor
class SlotNames {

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
   * The name of one slot in the page's language.
   *
   * @param words the word of its kind with its position words
   * @param number its number, or {@code null} for the only one
   */
  record Wording(@NotNull String words, @Nullable Integer number) {

    /**
     * Returns the name with its number.
     *
     * @return the text the page shows
     */
    @NotNull
    String text() {
      return number == null ? words : words + " " + number;
    }
  }

  /**
   * Words the name of a slot; no two slots under one parent share a text.
   *
   * @param slot the slot
   * @param locale the page's language
   * @return the name
   */
  @NotNull
  Wording of(@NotNull ResolvedSlotDto slot, @NotNull Locale locale) {
    LoadoutPartDto part = slot.part();
    return of(new SlotStep(slot.path(), slot.name(), part == null ? null : part.subType()), locale);
  }

  /**
   * Words the name of a slot from its building blocks alone.
   *
   * @param slot the slot
   * @param locale the page's language
   * @return the name
   */
  @NotNull
  Wording of(@NotNull SlotStep slot, @NotNull Locale locale) {
    StringBuilder words = new StringBuilder(slotWord(slot, locale));
    for (SlotPosition position : slot.name().positions()) {
      words.append(' ').append(word(POSITION + position.name().toLowerCase(Locale.ROOT), locale));
    }
    return new Wording(words.toString(), slot.name().number());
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

  /**
   * Returns the word of a slot's kind. Each word of its own belongs to a single kind, so slots of
   * two kinds never read the same.
   *
   * @param slot the slot
   * @param locale the page's language
   * @return the word
   */
  private @NotNull String slotWord(@NotNull SlotStep slot, @NotNull Locale locale) {
    LoadoutSlotKind kind = slot.name().kind();
    return switch (kind) {
      case TURRET -> {
        if (POINT_DEFENCE_TURRET.equals(slot.partSubType())) {
          yield word(KIND + "pointDefence", locale);
        }
        yield portSays(slot, REMOTE) ? word(KIND + "remoteTurret", locale) : kind(kind, locale);
      }
      case MISSILE_LAUNCHER ->
          portSays(slot, TORPEDO) ? word(KIND + "torpedoBay", locale) : kind(kind, locale);
      case WEAPON_GUN,
          TURRET_BASE,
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
          kind(kind, locale);
    };
  }

  private static boolean portSays(@NotNull SlotStep slot, @NotNull String word) {
    String port = slot.path().substring(slot.path().lastIndexOf(PATH_SEPARATOR) + 1);
    return WORD_BREAK.splitAsStream(port).anyMatch(word::equalsIgnoreCase);
  }

  private @NotNull String word(@NotNull String key, @NotNull Locale locale) {
    return messages.getMessage(key, null, locale);
  }
}
