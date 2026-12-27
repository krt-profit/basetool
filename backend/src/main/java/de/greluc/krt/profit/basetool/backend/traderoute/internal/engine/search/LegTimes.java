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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** How long the ships of a request fly from one terminal to another. */
@FunctionalInterface
public interface LegTimes {

  /** The time of a leg whose distance or drive is unknown (REQ-TRADE-016). */
  double UNKNOWN = Double.NaN;

  /** The time of a leg that is closed; no route flies it (REQ-TRADE-029). */
  double UNREACHABLE = Double.POSITIVE_INFINITY;

  /**
   * Returns the time of a leg.
   *
   * @param from the terminal it starts at
   * @param to the terminal it leads to
   * @return the seconds of the slowest ship, {@link #UNKNOWN} or {@link #UNREACHABLE}
   */
  double seconds(@NotNull UUID from, @NotNull UUID to);
}
