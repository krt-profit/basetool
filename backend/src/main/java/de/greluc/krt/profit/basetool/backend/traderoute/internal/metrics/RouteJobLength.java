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

/** How many stops a route job plans (REQ-TRADE-178). */
public enum RouteJobLength {

  /** Up to five stops. */
  SHORT,

  /** More than five stops. */
  LONG;

  /** From more stops on a job is a long one (REQ-TRADE-042). */
  private static final int MOST_STOPS_OF_A_SHORT_JOB = 5;

  /**
   * Finds the length of a job.
   *
   * @param stops the most stops it plans
   * @return the length
   */
  @NotNull
  public static RouteJobLength of(int stops) {
    return stops > MOST_STOPS_OF_A_SHORT_JOB ? LONG : SHORT;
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
