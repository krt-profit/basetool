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

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Cargo of one commodity bought at one stop and sold at a later one.
 *
 * @param commodityId the commodity
 * @param buyStop the position of the stop it is bought at
 * @param sellStop the position of the stop it is sold at
 * @param scuPerShip how much each ship carries, in the order of the ships
 * @param purchasePrice the price per SCU paid
 * @param salePrice the price per SCU received
 */
public record TradeRouteLot(
    @NotNull UUID commodityId,
    int buyStop,
    int sellStop,
    @NotNull @Unmodifiable List<Integer> scuPerShip,
    @NotNull BigDecimal purchasePrice,
    @NotNull BigDecimal salePrice) {

  /** Copies the list. */
  public TradeRouteLot {
    scuPerShip = List.copyOf(scuPerShip);
  }

  /**
   * Adds up what the ships carry.
   *
   * @return the SCU of all ships
   */
  public int scu() {
    return scuPerShip.stream().mapToInt(Integer::intValue).sum();
  }
}
