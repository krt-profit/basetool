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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

/** Why the leading source retired a catalogue row (REQ-CATX-003). */
enum ExchangeCatalogRetiredReason {

  /** The P4K sweep found the row gone from a complete catalogue. */
  P4K_DELETED,

  /** An admin hid the row through a P4K review case. */
  P4K_HIDDEN,

  /** UEX no longer lists the row. */
  UEX_DELETED,

  /** The Star Citizen Wiki no longer lists the row. */
  SC_WIKI_DELETED
}
