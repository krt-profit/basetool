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

import de.greluc.krt.profit.basetool.backend.loadout.api.ErkulLink;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLimits;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the limits of what a member types and sends, for every caller of the module; the web checks
 * the same ones before (REQ-LOADOUT-025).
 */
final class LoadoutLimitChecks {

  private static final Pattern LINK = Pattern.compile(ErkulLink.PATTERN, Pattern.CASE_INSENSITIVE);

  private LoadoutLimitChecks() {}

  /**
   * Refuses a name no loadout can have.
   *
   * @param name the stripped name
   * @throws LoadoutRefusedException when it is missing, blank or too long
   */
  static void requireName(@Nullable String name) {
    require(isText(name, LoadoutLimits.MAX_NAME), LoadoutProblemCode.LOADOUT_NAME_NOT_ALLOWED);
  }

  /**
   * Refuses a link that leads elsewhere than to Erkul.
   *
   * @param link the stripped link, or {@code null} for none
   * @throws LoadoutRefusedException when it is no such link or too long
   */
  static void requireLink(@Nullable String link) {
    require(
        link == null || (link.length() <= ErkulLink.MAX_LENGTH && LINK.matcher(link).matches()),
        LoadoutProblemCode.LOADOUT_LINK_NOT_ALLOWED);
  }

  /**
   * Refuses the text of a note out of its bounds.
   *
   * @param text the stripped text
   * @throws LoadoutRefusedException when it is missing, blank or too long
   */
  static void requireNote(@Nullable String text) {
    require(isText(text, LoadoutLimits.MAX_NOTE), LoadoutProblemCode.LOADOUT_NOTE_NOT_ALLOWED);
  }

  /**
   * Refuses a write that does not carry the counter its caller last saw.
   *
   * @param version the counter
   * @throws LoadoutRefusedException when it is missing or negative
   */
  static void requireVersion(@Nullable Long version) {
    require(version != null && version >= 0, LoadoutProblemCode.LOADOUT_VERSION_MISSING);
  }

  /**
   * Refuses a save that sets more slots than any ship has.
   *
   * @param request the save
   * @throws LoadoutRefusedException when it has too many entries or weapon assignments
   */
  static void requireSlotCount(@NotNull LoadoutEquipmentRequest request) {
    require(
        request.entries().size() <= LoadoutLimits.MAX_ENTRIES
            && request.assignments().size() <= LoadoutLimits.MAX_ENTRIES,
        LoadoutProblemCode.LOADOUT_TOO_MANY_SLOTS);
  }

  private static boolean isText(@Nullable String text, int longest) {
    return text != null && !text.isBlank() && text.length() <= longest;
  }

  private static void require(boolean held, @NotNull LoadoutProblemCode code) {
    if (!held) {
      throw new LoadoutRefusedException(code);
    }
  }
}
