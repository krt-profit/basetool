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
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What became of one stop of a stored route (REQ-TRADE-085).
 *
 * @param stop the position of the stop
 * @param obstacle why the stop cannot be flown, or {@code null} when it can
 * @param trades its trades with a deviation or another price; none for a terminal that is gone
 */
public record TradeRouteStopDeviation(
    int stop,
    @Nullable Obstacle obstacle,
    @NotNull @Unmodifiable List<TradeRouteTradeDeviation> trades) {

  /** Copies the list. */
  public TradeRouteStopDeviation {
    trades = List.copyOf(trades);
  }

  /** Why a stop cannot be flown. */
  public enum Obstacle {
    /** The terminal is missing or disabled. */
    TERMINAL_GONE,
    /** No way leads to its star system. */
    UNREACHABLE
  }
}
