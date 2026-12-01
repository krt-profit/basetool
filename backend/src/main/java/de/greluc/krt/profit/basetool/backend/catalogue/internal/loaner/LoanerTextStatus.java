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

/**
 * The state the page „Loaner-Matrix" shows for a text and filters by (REQ-HANGAR-027,
 * REQ-HANGAR-029).
 */
public enum LoanerTextStatus {

  /** Not yet confirmed or ignored. */
  OPEN,

  /** Confirmed, and every ship type it maps to may stand where the text stands. */
  CONFIRMED,

  /** Set to ignore. */
  IGNORED,

  /** A confirmed loaner text with a mapped type that is no longer a flight-ready game type. */
  RESTING
}
