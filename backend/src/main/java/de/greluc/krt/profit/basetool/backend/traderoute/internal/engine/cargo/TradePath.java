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
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/**
 * Buying a commodity at one stop and selling it at a later one.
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

  /** Sorts by buying stop, then selling stop, then commodity. */
  static final Comparator<TradePath> FLYING_ORDER =
      Comparator.comparingInt(TradePath::buyStop)
          .thenComparingInt(TradePath::sellStop)
          .thenComparingInt(TradePath::commodity);

  /** The stock of cargo that is aboard already. */
  private static final int BOUGHT = Integer.MAX_VALUE;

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

  /**
   * Finds the path a lot takes at the prices and amounts the stops offer now.
   *
   * @param lot the lot
   * @param stops what each stop trades, in flying order
   * @return the path, or nothing when one of the two stops no longer trades the commodity so
   */
  @NotNull
  static Optional<TradePath> like(@NotNull CargoLot lot, @NotNull List<StopOffers> stops) {
    StopOffers from = stops.get(lot.buyStop());
    StopOffers to = stops.get(lot.sellStop());
    int purchase = from.purchaseOf(lot.commodity());
    int sale = to.saleOf(lot.commodity());
    return purchase < 0 || sale < 0
        ? Optional.empty()
        : Optional.of(
            new TradePath(
                lot.commodity(),
                lot.buyStop(),
                lot.sellStop(),
                from.purchasePrice(purchase),
                to.salePrice(sale),
                from.stock(purchase),
                to.demand(sale)));
  }

  /**
   * Finds every stop that buys what is aboard, whatever it earns there.
   *
   * @param lot the cargo aboard, at the price it was bought for
   * @param stops what each stop trades, in flying order
   * @param openFrom the first stop it can be sold at
   * @return a path to each of them
   */
  @NotNull
  static List<TradePath> fromAboard(
      @NotNull CargoLot lot, @NotNull List<StopOffers> stops, int openFrom) {
    List<TradePath> paths = new ArrayList<>();
    for (int stop = openFrom; stop < stops.size(); stop++) {
      StopOffers offers = stops.get(stop);
      int sale = offers.saleOf(lot.commodity());
      if (sale >= 0) {
        paths.add(
            new TradePath(
                lot.commodity(),
                lot.buyStop(),
                stop,
                lot.purchasePrice(),
                offers.salePrice(sale),
                BOUGHT,
                offers.demand(sale)));
      }
    }
    return paths;
  }

  @NotNull
  static TradePath retained(@NotNull CargoLot lot, int end, int remaining) {
    return new TradePath(
        lot.commodity(),
        lot.buyStop(),
        end,
        lot.purchasePrice(),
        lot.purchasePrice(),
        BOUGHT,
        remaining);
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

  /** Whether a lot is bought and sold where this path buys and sells. */
  boolean carries(@NotNull CargoLot lot) {
    return purchase().equals(purchaseOf(lot)) && sellStop == lot.sellStop();
  }

  @NotNull
  static Side purchaseOf(@NotNull CargoLot lot) {
    return new Side(lot.commodity(), lot.buyStop());
  }

  @NotNull
  static Side saleOf(@NotNull CargoLot lot) {
    return new Side(lot.commodity(), lot.sellStop());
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
