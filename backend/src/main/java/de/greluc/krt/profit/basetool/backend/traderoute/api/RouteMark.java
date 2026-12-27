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

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * What a member found at a terminal: a commodity sold out or wanted no more, or only so much of it
 * left (REQ-TRADE-059).
 *
 * @param terminalId the terminal
 * @param commodityId the commodity
 * @param side what the route does with it there
 * @param remainingScu how much is left for all ships together, none when left out
 */
public record RouteMark(
    @NotNull UUID terminalId,
    @NotNull UUID commodityId,
    @NotNull TradeSide side,
    @Min(0) Integer remainingScu) {

  /** Fills in what the request leaves out. */
  public RouteMark {
    remainingScu = remainingScu == null ? 0 : remainingScu;
  }
}
