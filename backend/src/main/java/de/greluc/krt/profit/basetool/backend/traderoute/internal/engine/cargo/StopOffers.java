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

import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * What one stop of a route trades, laid out for the planner: at most one purchase and one sale per
 * commodity. Commodities are numbered from zero and money counts in hundredths of an aUEC.
 */
public final class StopOffers {

  /** The demand of a sale nobody reported, which only the hold limits (REQ-TRADE-035). */
  public static final int UNKNOWN_DEMAND = Integer.MAX_VALUE;

  private final int[] boughtCommodity;
  private final long[] purchasePrice;
  private final int[] stock;
  private final int[] soldCommodity;
  private final long[] salePrice;
  private final int[] demand;
  private final int commodityBound;

  /**
   * Lays out the offers of a stop.
   *
   * @param purchases what the route can buy there
   * @param sales what the route can sell there
   */
  public StopOffers(@NotNull List<Purchase> purchases, @NotNull List<Sale> sales) {
    boughtCommodity = purchases.stream().mapToInt(Purchase::commodity).toArray();
    purchasePrice = purchases.stream().mapToLong(Purchase::price).toArray();
    stock = purchases.stream().mapToInt(Purchase::stock).toArray();
    soldCommodity = sales.stream().mapToInt(Sale::commodity).toArray();
    salePrice = sales.stream().mapToLong(Sale::price).toArray();
    demand = sales.stream().mapToInt(Sale::demand).toArray();
    int highest = -1;
    for (int commodity : boughtCommodity) {
      highest = Math.max(highest, commodity);
    }
    for (int commodity : soldCommodity) {
      highest = Math.max(highest, commodity);
    }
    commodityBound = highest + 1;
  }

  private StopOffers(
      @NotNull StopOffers offers, long @NotNull [] purchasePrice, long @NotNull [] salePrice) {
    this.boughtCommodity = offers.boughtCommodity;
    this.purchasePrice = purchasePrice;
    this.stock = offers.stock;
    this.soldCommodity = offers.soldCommodity;
    this.salePrice = salePrice;
    this.demand = offers.demand;
    this.commodityBound = offers.commodityBound;
  }

  /**
   * Weights every price and charges for what an SCU costs beside it. Prices are rounded so that no
   * trade looks worse than it is.
   *
   * @param weight the factor of every price
   * @param perPurchase what an SCU bought costs on top
   * @param perSale what an SCU sold costs, taken off its price
   * @return the same offers with those prices
   */
  @NotNull
  public StopOffers weighted(double weight, double perPurchase, double perSale) {
    return new StopOffers(
        this,
        Arrays.stream(purchasePrice)
            .map(price -> (long) Math.floor(price * weight + perPurchase))
            .toArray(),
        Arrays.stream(salePrice)
            .map(price -> Math.max(0, (long) Math.ceil(price * weight - perSale)))
            .toArray());
  }

  /**
   * A commodity the terminal sells to the route.
   *
   * @param commodity the commodity's number
   * @param price the price per SCU
   * @param stock the SCU in stock, the most the route can buy
   */
  public record Purchase(int commodity, long price, int stock) {}

  /**
   * A commodity the terminal buys from the route.
   *
   * @param commodity the commodity's number
   * @param price the price per SCU
   * @param demand the SCU the terminal takes, or {@link #UNKNOWN_DEMAND}
   */
  public record Sale(int commodity, long price, int demand) {}

  /**
   * Returns the most a purchase here multiplies the money spent on it when it is sold at another
   * stop.
   *
   * @param later the other stop
   * @return the factor, one when nothing earns anything
   */
  public double bestRatioTo(@NotNull StopOffers later) {
    double best = 1;
    for (int purchase = 0; purchase < boughtCommodity.length; purchase++) {
      for (int sale = 0; sale < later.soldCommodity.length; sale++) {
        if (boughtCommodity[purchase] == later.soldCommodity[sale]) {
          best = Math.max(best, (double) later.salePrice[sale] / purchasePrice[purchase]);
        }
      }
    }
    return best;
  }

  /**
   * Returns what the terminal pays for a commodity.
   *
   * @param commodity the commodity's number
   * @return the price per SCU, zero when it does not buy it
   */
  public long priceFor(int commodity) {
    int sale = saleOf(commodity);
    return sale < 0 ? 0 : salePrice[sale];
  }

  /**
   * Returns how much of a commodity the terminal takes.
   *
   * @param commodity the commodity's number
   * @return the SCU, zero when it does not buy it
   */
  public int demandFor(int commodity) {
    int sale = saleOf(commodity);
    return sale < 0 ? 0 : demand[sale];
  }

  int commodityBound() {
    return commodityBound;
  }

  int purchaseCount() {
    return boughtCommodity.length;
  }

  int boughtCommodity(int index) {
    return boughtCommodity[index];
  }

  long purchasePrice(int index) {
    return purchasePrice[index];
  }

  int stock(int index) {
    return stock[index];
  }

  /** Returns the index of a commodity's purchase, negative without one. */
  int purchaseOf(int commodity) {
    return indexOf(boughtCommodity, commodity);
  }

  /** Returns the index of a commodity's sale, negative without one. */
  int saleOf(int commodity) {
    return indexOf(soldCommodity, commodity);
  }

  private static int indexOf(int @NotNull [] commodities, int commodity) {
    int index = commodities.length - 1;
    while (index >= 0 && commodities[index] != commodity) {
      index--;
    }
    return index;
  }

  int saleCount() {
    return soldCommodity.length;
  }

  int soldCommodity(int index) {
    return soldCommodity[index];
  }

  long salePrice(int index) {
    return salePrice[index];
  }

  int demand(int index) {
    return demand[index];
  }
}
