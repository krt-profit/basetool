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
 * Cargo of one commodity bought at one landing and sold at a later one.
 *
 * @param commodityId the commodity
 * @param buyStop the landing it is bought at, counted from zero in flying order
 * @param sellStop the landing it is sold at
 * @param scuPerShip how much each ship carries, in the order of the ships
 * @param purchasePrice the expected price per SCU, or what cargo aboard cost, in hundredths of an
 *     aUEC
 * @param salePrice the expected price per SCU received, in hundredths of an aUEC
 */
public record RouteLot(
    @NotNull UUID commodityId,
    int buyStop,
    int sellStop,
    @NotNull @Unmodifiable List<Integer> scuPerShip,
    long purchasePrice,
    long salePrice) {

  /** Copies the list. */
  public RouteLot {
    scuPerShip = List.copyOf(scuPerShip);
  }

  /**
   * Returns the cargo without its prices.
   *
   * @return what is carried
   */
  @NotNull
  public WantedLot wanted() {
    return new WantedLot(commodityId, buyStop, sellStop, scuPerShip);
  }
}
