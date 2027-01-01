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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

/** Why the member should check a loading assumption (REQ-TRADE-015). */
public enum TradeLoadingConcern {
  /** At least one part of the box data is missing. */
  BOXES_UNKNOWN,
  /** No reported box size works at both ends and on the ship. */
  BOXES_INCOMPATIBLE,
  /** The quantity leaves a remainder with whole boxes. */
  PARTIAL_BOX,
  /** The timing model assumes a box mix the crew may have to change. */
  BOX_TIME,
  /** The grids that take the boxes have too little space. */
  GRID_SPACE,
  /** The plan has only a frozen summary of the hold. */
  GRID_UNKNOWN,
  /** The ship has no dock information. */
  DOCK_UNKNOWN,
  /** The ship is reported without a dock. */
  DOCK_CONFLICT
}
