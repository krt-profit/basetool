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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics;

import java.util.Locale;
import org.jetbrains.annotations.NotNull;

/** Why a route job was not taken on (REQ-TRADE-042). */
public enum RouteJobRefusal {

  /** The queue of the short searches is full. */
  SEARCH_LANE_FULL,

  /** The queue of the long searches is full. */
  LONG_SLOT_FULL,

  /** The one exchange place of the short searches is taken. */
  EXCHANGE_SLOT_BUSY,

  /** The queue of the edit steps is full. */
  FAST_LANE_FULL,

  /** The member has as many edit steps under way as one may have. */
  EDIT_LIMIT,

  /** The member's jobs of this minute are used up. */
  BUDGET,

  /** The exchange client's jobs of this day are used up; the gateway refuses and counts those. */
  DAILY_CAP;

  /**
   * Returns the metric label.
   *
   * @return the {@code reason} label
   */
  @NotNull
  String label() {
    return name().toLowerCase(Locale.ROOT);
  }
}
