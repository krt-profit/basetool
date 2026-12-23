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
import org.jetbrains.annotations.NotNull;

/** How a calculation ended, the only label of its histogram (REQ-OBS-030). */
enum LoadoutCalculationOutcome {
  /** The values were computed, or the loadout is dormant. */
  SUCCEEDED,
  /** The request named a ship, an item or a slot it may not. */
  REFUSED,
  /** The calculation broke. */
  FAILED;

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
