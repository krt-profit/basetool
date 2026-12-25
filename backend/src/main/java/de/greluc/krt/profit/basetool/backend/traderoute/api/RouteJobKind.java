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

/** What a route job computes (REQ-TRADE-039, REQ-TRADE-044). */
public enum RouteJobKind {
  /** The best routes of a request. */
  SEARCH,
  /** The cargo of a given stop order. */
  REPLAN,
  /** The best stops around the pinned ones. */
  OPTIMISE,
  /** The best terminals for a stop at one position. */
  CANDIDATES,
  /** What else a stop can load. */
  ALTERNATIVES,

  /**
   * The cargo of a mission route for a reader who may not see the loadouts it counts with; nothing
   * starts from it (REQ-TRADE-104).
   */
  CHECK;

  /**
   * Whether the job is one of the searches, of which a member has one per channel (REQ-TRADE-042).
   *
   * @return {@code false} for a job of the fast lane
   */
  public boolean isSearch() {
    return this == SEARCH || this == OPTIMISE;
  }

  /**
   * Whether the result is a route the next edit can start from (REQ-TRADE-050).
   *
   * @return {@code false} for a result that is a list
   */
  public boolean yieldsRoutes() {
    return this != CANDIDATES && this != ALTERNATIVES && this != CHECK;
  }
}
