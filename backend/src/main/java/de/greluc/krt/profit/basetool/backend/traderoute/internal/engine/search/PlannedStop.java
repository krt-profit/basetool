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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One landing of a route with its cargo and its time (REQ-TRADE-009, REQ-TRADE-038).
 *
 * @param terminalId the terminal
 * @param marked whether it is a stop only because the member named it
 * @param trades the sales, then the purchases, each by the commodity's id
 * @param ships what each ship does, in the order of the ships
 * @param overheadSeconds arrival and departure; zero for a stop at the place of the one before and
 *     for a round trip's return
 * @param surchargeSeconds what further ships that load or unload add
 */
public record PlannedStop(
    @NotNull UUID terminalId,
    boolean marked,
    @NotNull @Unmodifiable List<TradeLine> trades,
    @NotNull @Unmodifiable List<ShipHandling> ships,
    double overheadSeconds,
    double surchargeSeconds) {

  /** Copies the lists. */
  public PlannedStop {
    trades = List.copyOf(trades);
    ships = List.copyOf(ships);
  }

  /**
   * Returns how long the slowest ship loads and unloads.
   *
   * @return the seconds
   */
  public double loadingSeconds() {
    return ships.stream().mapToDouble(ShipHandling::seconds).max().orElse(0);
  }
}
