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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import java.util.Locale;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a member set on one slot (REQ-LOADOUT-003).
 *
 * @param slot the slot's path, the port names from the ship down joined with {@code /}
 * @param itemId the part, or {@code null} for a slot left explicitly empty
 * @param provenance what the member recorded about the part, or {@code null} for an empty slot
 */
record SlotEntry(@NotNull String slot, @Nullable UUID itemId, @Nullable Provenance provenance)
    implements SlotSetting<SlotEntry> {

  /**
   * Turns a path into the form two spellings of the same slot share (REQ-LOADOUT-004).
   *
   * @param path the path
   * @return the path in lower case
   */
  static @NotNull String key(@NotNull String path) {
    return path.toLowerCase(Locale.ROOT);
  }

  @Override
  public @NotNull SlotEntry spelled(@NotNull String spelling) {
    return new SlotEntry(spelling, itemId, provenance);
  }

  /**
   * Tells whether a slot is another one or hangs somewhere below it.
   *
   * @param key the slot's key
   * @param upperKey the other slot's key
   * @return {@code true} for the slot itself and every one below it
   */
  static boolean atOrBelow(@NotNull String key, @NotNull String upperKey) {
    return key.equals(upperKey) || key.startsWith(upperKey + LoadoutPort.PATH_SEPARATOR);
  }

  /**
   * Returns the path a slot at or below one slot has at or below another.
   *
   * @param path the slot's path
   * @param from the path of the slot it is at or below
   * @param to the path of the other slot
   * @return the path there
   */
  static @NotNull String relocated(@NotNull String path, @NotNull String from, @NotNull String to) {
    return to + path.substring(from.length());
  }

  /**
   * Names the entry's part.
   *
   * @param catalogue a snapshot that holds it
   * @return the slot with its part
   */
  @NotNull
  SlotPartDto named(@NotNull LoadoutCatalogue catalogue) {
    return new SlotPartDto(
        slot, LoadoutPartDto.ofNullable(itemId == null ? null : catalogue.item(itemId)));
  }

  /**
   * Replaces what is recorded about the part.
   *
   * @param recorded the new record
   * @return the entry with it
   */
  @NotNull
  SlotEntry with(@NotNull Provenance recorded) {
    return new SlotEntry(slot, itemId, recorded);
  }

  /**
   * Tells whether the entry holds a crafted part.
   *
   * @return {@code true} with a part the member recorded as crafted
   */
  boolean crafted() {
    return itemId != null && provenance != null && provenance.crafted();
  }
}
