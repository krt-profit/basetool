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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How an edited route differs from the one before (REQ-TRADE-051, REQ-TRADE-057).
 *
 * @param keptPlan whether the cargo is the last full plan cut to what still works
 * @param before the figures of the route before
 * @param lines every purchase and its sale of either plan, in the order of the stops
 */
public record TradeRouteChange(
    boolean keptPlan,
    @NotNull TradeRouteFigures before,
    @NotNull @Unmodifiable List<TradeRouteChangeLine> lines) {

  /** Copies the list. */
  public TradeRouteChange {
    lines = List.copyOf(lines);
  }
}
