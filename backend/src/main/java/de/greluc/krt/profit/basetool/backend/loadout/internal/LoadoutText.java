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

import org.jetbrains.annotations.Nullable;

/** How the texts a member types for a loadout are normalized before they are checked and stored. */
final class LoadoutText {

  /** The longest name of a loadout, in characters (REQ-LOADOUT-001). */
  static final int MAX_NAME = 60;

  /** The longest private note, in characters (REQ-LOADOUT-009). */
  static final int MAX_NOTE = 2000;

  private LoadoutText() {}

  /**
   * Strips a required text.
   *
   * @param text the text as received
   * @return the stripped text, or {@code null} when none was sent
   */
  static @Nullable String stripped(@Nullable String text) {
    return text == null ? null : text.strip();
  }

  /**
   * Strips an optional text and turns a blank one into none.
   *
   * @param text the text as received
   * @return the stripped text, or {@code null} when it is missing or blank
   */
  static @Nullable String strippedOrNull(@Nullable String text) {
    return text == null || text.isBlank() ? null : text.strip();
  }
}
