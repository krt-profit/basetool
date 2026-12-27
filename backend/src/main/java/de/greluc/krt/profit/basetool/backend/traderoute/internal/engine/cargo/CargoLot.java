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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo;

/**
 * Some SCU of one commodity, bought at one stop and sold at a later one.
 *
 * @param commodity the commodity's number
 * @param buyStop the stop it is bought at, counted from zero in flying order
 * @param sellStop the stop it is sold at
 * @param scu how much
 * @param purchasePrice the price per SCU paid, in hundredths of an aUEC
 * @param salePrice the price per SCU received, in hundredths of an aUEC
 */
public record CargoLot(
    int commodity, int buyStop, int sellStop, int scu, long purchasePrice, long salePrice) {

  /**
   * Returns what the lot costs.
   *
   * @return hundredths of an aUEC
   */
  public long cost() {
    return purchasePrice * scu;
  }

  /**
   * Returns what the lot brings in.
   *
   * @return hundredths of an aUEC
   */
  public long revenue() {
    return salePrice * scu;
  }

  /**
   * Returns what the lot earns.
   *
   * @return hundredths of an aUEC
   */
  public long profit() {
    return revenue() - cost();
  }
}
