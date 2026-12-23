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
record SlotEntry(@NotNull String slot, @Nullable UUID itemId, @Nullable Provenance provenance) {

  /** The longest path of a slot, in characters. */
  static final int MAX_PATH = 1000;

  /**
   * Turns a path into the form two spellings of the same slot share (REQ-LOADOUT-004).
   *
   * @param path the path
   * @return the path in lower case
   */
  static @NotNull String key(@NotNull String path) {
    return path.toLowerCase(Locale.ROOT);
  }

  /**
   * Returns this entry's slot in the form two spellings share.
   *
   * @return the key
   */
  @NotNull
  String key() {
    return key(slot);
  }

  /**
   * Spells the slot another way.
   *
   * @param spelling the same path in another spelling
   * @return the entry with that spelling
   */
  @NotNull
  SlotEntry spelled(@NotNull String spelling) {
    return new SlotEntry(spelling, itemId, provenance);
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
