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

package de.greluc.krt.profit.basetool.backend.travel.api;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Why a leg is an estimate (REQ-TRADE-016). */
@Getter
@RequiredArgsConstructor
public enum TravelEstimate {

  /** UEX's distance between two orbits stands in for a missing position. */
  ORBIT_DISTANCE(true),

  /** The position of the body around an end stands in for the end's own missing one. */
  SURROUNDING_POSITION(true),

  /**
   * The way to a celestial body ends at its centre, because the radius of its surface is unknown.
   */
  BODY_CENTRE(true),

  /** The jumps around the body both ends stand on are not modelled, only the arc between them. */
  SURFACE_ARC(false);

  /** Whether the distance is an estimate as well and not the time alone. */
  private final boolean ofDistance;
}
