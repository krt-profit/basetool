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

/** Where a route job stands (REQ-TRADE-039, REQ-TRADE-041). */
public enum RouteJobStatus {
  /** It waits for a free slot. */
  QUEUED,
  /** It computes. */
  RUNNING,
  /** It is done. */
  COMPLETED,
  /** The deadline ended it; the best found by then is its result. */
  DEADLINE,
  /** The member ended it; the best found by then is its result. */
  STOPPED,
  /** A newer search of the same channel replaced it. */
  DISCARDED,
  /** It broke off without a result and has to be started again. */
  ABORTED;

  /**
   * Whether the job is over.
   *
   * @return {@code false} while its result can still change
   */
  public boolean isEnded() {
    return this != QUEUED && this != RUNNING;
  }
}
