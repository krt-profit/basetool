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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.time.Instant;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One side of a commodity's price at a terminal that a route can use (REQ-TRADE-035).
 *
 * @param terminalId the terminal
 * @param commodityId the commodity
 * @param side what the route does with it there
 * @param price the price per SCU in hundredths of an aUEC
 * @param scu the SCU in stock for a purchase, the demand for a sale, or {@code null} when a sale's
 *     demand is unknown
 * @param age the price's age band, never expired
 * @param likely whether the stock or demand is probably there (REQ-TRADE-005)
 * @param reportedAt when the price was reported
 */
public record RouteOffer(
    @NotNull UUID terminalId,
    @NotNull UUID commodityId,
    @NotNull TradeSide side,
    long price,
    @With @Nullable Integer scu,
    @NotNull TradePriceAge age,
    boolean likely,
    @NotNull Instant reportedAt) {

  /**
   * Returns what one run may trade (REQ-TRADE-036).
   *
   * @param runs how often the route is to be flown
   * @return the SCU, or {@code null} when the demand is unknown
   */
  @Nullable
  public Integer scuPerRun(int runs) {
    return scu == null ? null : Integer.valueOf(scu / runs);
  }
}
