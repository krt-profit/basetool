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

/**
 * The kind of place a commodity terminal stands at, a place filter of a request (REQ-TRADE-023).
 */
public enum LocationKind {

  /** A space station, a jump-point station included. */
  SPACE_STATION,

  /** A city. */
  CITY,

  /** An outpost. */
  OUTPOST,

  /** Any other place: directly under a planet, a moon, an orbit or a point of interest. */
  OTHER
}
