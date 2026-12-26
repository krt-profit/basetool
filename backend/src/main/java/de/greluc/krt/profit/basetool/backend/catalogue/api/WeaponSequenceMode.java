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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.Map;
import org.jetbrains.annotations.Nullable;

/** What the trigger does to a weapon's fire sequence (REQ-P4K-119). */
public enum WeaponSequenceMode {
  /** Each step needs a trigger pull of its own. */
  INDIVIDUALLY,
  /** One trigger pull fires the steps to the end. */
  AUTOMATICALLY,
  /** The steps start over while the trigger is held. */
  LOOPING;

  /** The modes by their name in the catalogue. */
  private static final Map<String, WeaponSequenceMode> BY_NAME =
      Map.of(
          "Individually", INDIVIDUALLY,
          "Automatically", AUTOMATICALLY,
          "Looping", LOOPING);

  /**
   * Resolves the catalogue's name of a mode.
   *
   * @param name the name, or {@code null}
   * @return the mode, or {@code null} for an unknown or no name
   */
  @Nullable
  public static WeaponSequenceMode ofName(@Nullable String name) {
    return name == null ? null : BY_NAME.get(name);
  }
}
