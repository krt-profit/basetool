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

/** Whether players see a starmap object, and why they do not (REQ-P4K-038). */
public enum MapObjectVisibility {

  /** The visibility rule or an admin shows it. */
  VISIBLE,

  /** The rule hides it: the game does, or it lies in no live star system or has no position. */
  HIDDEN_BY_RULE,

  /** An admin hid it. */
  HIDDEN_BY_ADMIN,

  /** The last import no longer has it. */
  RETIRED
}
