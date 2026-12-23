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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

/** What the starmap says about an object that is not simply shown (REQ-MAP-009). */
public enum MapObjectMark {

  /** The game hides the object; it is drawn because it is a storage place. */
  HIDDEN_IN_GAME,

  /** The object has no position, so only lists name it. */
  POSITION_UNKNOWN,

  /** An admin hid the storage place from the map; only lists name it. */
  HIDDEN_BY_ADMIN,

  /** The last import no longer has the storage place; only lists name it. */
  NOT_IN_GAME
}
