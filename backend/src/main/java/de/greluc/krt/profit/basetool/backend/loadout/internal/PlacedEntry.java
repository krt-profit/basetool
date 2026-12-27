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
 * A member's entry that found its slot in the current Build.
 *
 * @param path the slot's path as the catalogue spells it
 * @param judged the entry with its verdict
 */
record PlacedEntry(@NotNull String path, @NotNull JudgedEntry judged) {

  /**
   * Returns the entry in the catalogue's spelling.
   *
   * @return the entry
   */
  @NotNull
  SlotEntry spelled() {
    return judged.entry().spelled(path);
  }
}
