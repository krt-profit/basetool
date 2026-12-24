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

/** What a stop of a route breaks of the request it stays on all the same (REQ-TRADE-062). */
public enum StopViolation {
  /** Its star system is not among the chosen ones. */
  STAR_SYSTEM,
  /** Its kind of place is not among the chosen ones. */
  LOCATION_KIND,
  /** It offers none of the chosen loading modes. */
  LOADING_MODE,
  /** It has no refuelling. */
  REFUELLING,
  /** It lies outside the armistice zones. */
  ARMISTICE,
  /** It is monitored or unmonitored, against the choice. */
  MONITORING,
  /** The members rate its place as more dangerous than allowed. */
  DANGER,
  /** The members rate its bugs as worse than allowed. */
  BUGS,
  /** It is on the exclusion list. */
  EXCLUDED,
  /** It lies in an avoided star system or at an avoided jump connection. */
  AVOIDED,
  /** The route starts there although it has another start terminal. */
  START,
  /** The route ends there although it has another end terminal. */
  END,
  /** It is a stop more than the request asks for. */
  STOP_COUNT
}
