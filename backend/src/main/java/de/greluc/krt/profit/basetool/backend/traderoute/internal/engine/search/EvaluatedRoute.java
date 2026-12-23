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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlan;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A stop order with its cargo and its time.
 *
 * @param order the stops
 * @param plans the cargo of each ship, in the order of the ships
 * @param profit what all ships earn together, in hundredths of an aUEC
 * @param seconds the duration, {@link LegTimes#UNKNOWN} with an unknown leg
 * @param value how good it is for the goal
 * @param payable whether every ship can pay for its cargo; if not, the profit is that of a common
 *     purse
 */
record EvaluatedRoute(
    @NotNull StopOrder order,
    @NotNull @Unmodifiable List<CargoPlan> plans,
    long profit,
    double seconds,
    double value,
    boolean payable) {

  /** Copies the plans. */
  EvaluatedRoute {
    plans = List.copyOf(plans);
  }

  /**
   * Returns the cash the ships need at the start together.
   *
   * @return hundredths of an aUEC
   */
  long capital() {
    return plans.stream().mapToLong(CargoPlan::peakOutlay).sum();
  }
}
