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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

/** What one edit of a draft does (REQ-LOADOUT-028). */
public enum LoadoutEditKind {
  /** Mounts a part. */
  MOUNT,
  /** Leaves a slot explicitly empty. */
  EMPTY,
  /** Lets a slot and everything below it follow the default loadout again. */
  RESET,
  /** Says who fires a top mount. */
  ASSIGN,
  /** Chooses the paint. */
  PAINT
}
