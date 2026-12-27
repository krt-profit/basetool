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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

/**
 * Whether a member hears that loadouts went with a ship that left their hangar (REQ-LOADOUT-055).
 */
enum LoadoutLossNotice {

  /** The member did not remove the ship. */
  ALWAYS,

  /** A web write, which an administrator may do for the member: only the member's own is silent. */
  UNLESS_OWNER_ACTS,

  /** A write that acts for the member, or one that leaves nobody to tell. */
  NEVER
}
