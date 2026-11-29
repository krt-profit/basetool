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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

/** What an administrator decided about a text of the loaner matrix (REQ-HANGAR-027). */
public enum LoanerTextResolution {

  /** No administrator has confirmed or ignored the text yet. */
  OPEN,

  /** An administrator confirmed the ship types the text maps to. */
  CONFIRMED,

  /** An administrator set the text to ignore; it maps to no ship type and grants nothing. */
  IGNORED
}
