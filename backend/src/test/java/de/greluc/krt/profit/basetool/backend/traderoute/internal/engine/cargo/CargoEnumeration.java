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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The best profit of one ship found by trying every whole amount at every stop: first every way to
 * sell what is aboard, then every way to buy.
 */
final class CargoEnumeration {

  private static final long UNLIMITED = Long.MAX_VALUE / 4;

  private final List<StopOffers> stops;
  private final int hold;
  private final int commodities;
  private final Map<List<Object>, Long> known = new HashMap<>();

  private CargoEnumeration(List<StopOffers> stops, int hold) {
    this.stops = stops;
    this.hold = hold;
    this.commodities = stops.stream().mapToInt(StopOffers::commodityBound).max().orElse(0);
  }

  /** Returns the best profit in the unit of the prices. */
  static long bestProfit(List<StopOffers> stops, CargoHold hold) {
    long capital = hold.capital() == null ? UNLIMITED : hold.capital();
    CargoEnumeration search = new CargoEnumeration(stops, hold.scu());
    return search.finalCash(0, new int[search.commodities], capital) - capital;
  }

  /** Returns the most cash at the end; cargo left aboard is worth nothing. */
  private long finalCash(int stop, int[] aboard, long cash) {
    if (stop == stops.size()) {
      return cash;
    }
    List<Object> state = List.of(stop, Arrays.toString(aboard), cash);
    Long found = known.get(state);
    if (found == null) {
      found = sell(stop, 0, aboard.clone(), cash);
      known.put(state, found);
    }
    return found;
  }

  private long sell(int stop, int offer, int[] aboard, long cash) {
    StopOffers offers = stops.get(stop);
    if (offer == offers.saleCount()) {
      return buy(stop, 0, aboard, cash);
    }
    int commodity = offers.soldCommodity(offer);
    int most = Math.min(aboard[commodity], offers.demand(offer));
    long best = Long.MIN_VALUE;
    for (int scu = 0; scu <= most; scu++) {
      aboard[commodity] -= scu;
      best = Math.max(best, sell(stop, offer + 1, aboard, cash + scu * offers.salePrice(offer)));
      aboard[commodity] += scu;
    }
    return best;
  }

  private long buy(int stop, int offer, int[] aboard, long cash) {
    StopOffers offers = stops.get(stop);
    if (offer == offers.purchaseCount()) {
      return finalCash(stop + 1, aboard, cash);
    }
    int commodity = offers.boughtCommodity(offer);
    long price = offers.purchasePrice(offer);
    int free = hold - Arrays.stream(aboard).sum();
    long best = Long.MIN_VALUE;
    for (int scu = 0; scu <= Math.min(free, offers.stock(offer)) && scu * price <= cash; scu++) {
      aboard[commodity] += scu;
      best = Math.max(best, buy(stop, offer + 1, aboard, cash - scu * price));
      aboard[commodity] -= scu;
    }
    return best;
  }
}
