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

import org.jetbrains.annotations.NotNull;

/**
 * Something a member set on a slot, which the slot's path identifies (REQ-LOADOUT-004).
 *
 * @param <T> the setting's own type
 */
interface SlotSetting<T extends SlotSetting<T>> {

  /**
   * Returns the slot.
   *
   * @return the slot's path, the port names from the ship down joined with {@code /}
   */
  @NotNull
  String slot();

  /**
   * Returns this setting's slot in the form two spellings share.
   *
   * @return the key
   */
  @NotNull
  default String key() {
    return SlotEntry.key(slot());
  }

  /**
   * Spells the slot another way.
   *
   * @param spelling the same path in another spelling
   * @return the setting with that spelling
   */
  @NotNull
  T spelled(@NotNull String spelling);
}
