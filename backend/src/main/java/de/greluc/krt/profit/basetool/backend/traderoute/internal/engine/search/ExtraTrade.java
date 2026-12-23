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

/**
 * A trade that can join a route whose other cargo stays (REQ-TRADE-060).
 *
 * @param commodityId the commodity
 * @param buyStop the landing it is bought at, counted from zero in flying order
 * @param sellStop the landing it is sold at
 * @param scu how much all ships carry together
 * @param purchasePrice the price per SCU paid, in hundredths of an aUEC
 * @param salePrice the price per SCU received, in hundredths of an aUEC
 */
public record ExtraTrade(
    @NotNull UUID commodityId,
    int buyStop,
    int sellStop,
    int scu,
    long purchasePrice,
    long salePrice) {

  /**
   * Returns what the trade adds.
   *
   * @return hundredths of an aUEC
   */
  public long profit() {
    return (salePrice - purchasePrice) * scu;
  }
}
