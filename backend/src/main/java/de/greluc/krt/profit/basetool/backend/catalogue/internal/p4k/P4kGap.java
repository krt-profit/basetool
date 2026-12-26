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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

/** Why the catalogue carries no value for a fact (REQ-P4K-034). */
public enum P4kGap {

  /** The source leaves the fact out or explicitly stores none, so a stored value is outdated. */
  UNSTATED,

  /** The source links to a record the game does not have, so a stored link is outdated. */
  DANGLING,

  /** The source states the fact and the catalogue cannot read it, so a stored value stays. */
  UNREADABLE,

  /** The catalogue does not tell about the fact at all, so a stored value stays. */
  UNKNOWN;

  /**
   * Whether a stored value outlives the missing one.
   *
   * @return {@code true} when the catalogue does not give a value the source may state
   */
  public boolean keepsStored() {
    return this == UNREADABLE || this == UNKNOWN;
  }
}
