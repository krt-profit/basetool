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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a route buys or sells of one commodity at a stop.
 *
 * @param offer the row it trades on; a sale whose row states no amount has an unknown demand
 *     (REQ-TRADE-035)
 * @param scu how much all ships trade together
 * @param scuPerShip how much each ship trades, in the order of the ships
 */
public record TradeLine(
    @NotNull RouteOffer offer, int scu, @NotNull @Unmodifiable List<Integer> scuPerShip) {

  /** Copies the list. */
  public TradeLine {
    scuPerShip = List.copyOf(scuPerShip);
  }
}
