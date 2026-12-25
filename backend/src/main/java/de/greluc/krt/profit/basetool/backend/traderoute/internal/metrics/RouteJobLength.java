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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;

/** How many stops a route job plans (REQ-TRADE-178). */
public enum RouteJobLength {

  /** Up to five stops. */
  SHORT,

  /** More than five stops. */
  LONG;

  /**
   * Finds the length of a job.
   *
   * @param stops the most stops it plans
   * @return the length
   */
  @NotNull
  public static RouteJobLength of(int stops) {
    return stops > RouteRequestLimits.SHORT_SEARCH_STOPS ? LONG : SHORT;
  }

  /**
   * Returns the metric label.
   *
   * @return the {@code length} label
   */
  @NotNull
  String label() {
    return name().toLowerCase(Locale.ROOT);
  }
}
