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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import org.jetbrains.annotations.NotNull;

/** Where a new loadout comes from, as its audit row names it (REQ-LOADOUT-045). */
enum LoadoutOrigin {

  /** The member created it empty. */
  CREATED,

  /** The member copied another loadout of the ship. */
  COPIED,

  /** The member took over a shared one. */
  TAKEN_OVER,

  /** The undo of a ship's deletion brought it back. */
  RESTORED;

  /** The detail that holds the number of slots a loadout sets. */
  static final String ENTRIES = "entries";

  /**
   * Builds the details of the audit row.
   *
   * @param entries how many slots the new loadout sets
   * @return the details
   */
  @NotNull
  AuditDetails details(int entries) {
    return AuditDetails.of("origin", this).with(ENTRIES, entries);
  }
}
