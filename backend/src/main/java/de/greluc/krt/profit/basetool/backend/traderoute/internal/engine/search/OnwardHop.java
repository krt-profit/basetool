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
 * An estimate of the best flight after a stop: one hop with the common hold and the cash at hand.
 *
 * @param terminalId where it leads
 * @param cargo the SCU by commodity, the largest amount first
 * @param profit what it earns with the safety margin, in hundredths of an aUEC
 * @param expectedProfit what it earns at the expected prices, in hundredths of an aUEC
 * @param seconds how long it takes with its loading, {@link LegTimes#UNKNOWN} when nothing tells
 */
public record OnwardHop(
    @NotNull UUID terminalId,
    @NotNull @Unmodifiable List<Cargo> cargo,
    long profit,
    long expectedProfit,
    double seconds) {

  /** Copies the cargo. */
  public OnwardHop {
    cargo = List.copyOf(cargo);
  }

  /**
   * Some SCU of a commodity.
   *
   * @param commodityId the commodity
   * @param scu how much
   */
  public record Cargo(@NotNull UUID commodityId, int scu) {}
}
