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

import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Buying a commodity at one stop and selling it at a later one for more.
 *
 * @param commodity the commodity's number
 * @param buyStop the stop it is bought at
 * @param sellStop the stop it is sold at
 * @param purchasePrice the price per SCU paid
 * @param salePrice the price per SCU received
 * @param stock the SCU in stock where it is bought
 * @param demand the SCU wanted where it is sold
 */
record TradePath(
    int commodity,
    int buyStop,
    int sellStop,
    long purchasePrice,
    long salePrice,
    int stock,
    int demand) {

  /**
   * Finds every path that earns something.
   *
   * @param stops what each stop trades, in flying order
   * @return the paths by buying stop, then selling stop
   */
  @NotNull
  static List<TradePath> along(@NotNull List<StopOffers> stops) {
    List<TradePath> paths = new ArrayList<>();
    for (int buyStop = 0; buyStop < stops.size() - 1; buyStop++) {
      for (int sellStop = buyStop + 1; sellStop < stops.size(); sellStop++) {
        addBetween(stops.get(buyStop), buyStop, stops.get(sellStop), sellStop, paths);
      }
    }
    return paths;
  }

  private static void addBetween(
      StopOffers from, int buyStop, StopOffers to, int sellStop, List<TradePath> paths) {
    for (int p = 0; p < from.purchaseCount(); p++) {
      for (int s = 0; s < to.saleCount(); s++) {
        if (from.boughtCommodity(p) == to.soldCommodity(s)
            && from.purchasePrice(p) < to.salePrice(s)) {
          paths.add(
              new TradePath(
                  from.boughtCommodity(p),
                  buyStop,
                  sellStop,
                  from.purchasePrice(p),
                  to.salePrice(s),
                  from.stock(p),
                  to.demand(s)));
        }
      }
    }
  }

  long margin() {
    return salePrice - purchasePrice;
  }

  @NotNull
  Side purchase() {
    return new Side(commodity, buyStop);
  }

  @NotNull
  Side sale() {
    return new Side(commodity, sellStop);
  }

  @NotNull
  CargoLot lot(int scu) {
    return new CargoLot(commodity, buyStop, sellStop, scu, purchasePrice, salePrice);
  }

  /**
   * An offer several paths can share.
   *
   * @param commodity the commodity's number
   * @param stop the stop it is traded at
   */
  record Side(int commodity, int stop) {}
}
