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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import de.greluc.krt.profit.basetool.backend.blueprint.api.RecipeQualityRequest;

/** How long and how many the parts of a loadout can be, for the web and every other writer. */
public final class LoadoutLimits {

  /** The longest name of a loadout, in characters (REQ-LOADOUT-001). */
  public static final int MAX_NAME = 60;

  /** The longest private note, in characters (REQ-LOADOUT-009). */
  public static final int MAX_NOTE = 2000;

  /** The longest path of a slot, in characters. */
  public static final int MAX_SLOT_PATH = 1000;

  /** The most slots a save sets; no ship has as many (REQ-LOADOUT-005). */
  public static final int MAX_ENTRIES = 500;

  /** The most qualities one slot takes; no recipe has as many positions. */
  public static final int MAX_QUALITIES = RecipeQualityRequest.MAX_ENTRIES;

  private LoadoutLimits() {}
}
