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

/** Where the part that counts on a slot comes from (REQ-LOADOUT-024). */
public enum PartOrigin {

  /** The member's entry, an explicitly empty slot included. */
  ENTRY,

  /** The default loadout of the ship, or of the part mounted above. */
  DEFAULT,

  /** The factory part, in place of an entry that no longer holds (REQ-LOADOUT-016). */
  STAND_IN
}
