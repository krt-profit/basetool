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

/** What a flight was started from (REQ-TRADE-133). */
public enum FlightSourceKind {
  /** A computed route nobody stored. */
  COMPUTED,
  /** One of the member's saved routes. */
  SAVED,
  /** A route of an org unit. */
  UNIT,
  /** A route opened by its share code. */
  SHARED,
  /** The stored plan of a mission route, flown by its fleet (REQ-TRADE-136). */
  MISSION
}
