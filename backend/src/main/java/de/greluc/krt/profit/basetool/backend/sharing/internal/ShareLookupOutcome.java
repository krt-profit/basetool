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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;

/** What came of one lookup of a share code, the only label of its counter (REQ-OBS-030). */
enum ShareLookupOutcome {
  /** The code opened a loadout. */
  LOADOUT,
  /** The code opened a route. */
  ROUTE,
  /** The text is no code, or nothing opens under it. */
  UNKNOWN,
  /** The member's budget was spent. */
  LIMITED;

  /**
   * Names the outcome of a code that opened something.
   *
   * @param kind what it opened
   * @return the outcome
   */
  static @NotNull ShareLookupOutcome of(@NotNull ShareKind kind) {
    return switch (kind) {
      case LOADOUT -> LOADOUT;
      case ROUTE -> ROUTE;
    };
  }

  /**
   * Returns the value of the metric label.
   *
   * @return the name in lower case
   */
  @NotNull
  String label() {
    return name().toLowerCase(Locale.ROOT);
  }
}
