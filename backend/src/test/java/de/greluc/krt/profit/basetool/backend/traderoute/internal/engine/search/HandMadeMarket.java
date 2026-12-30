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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.BoxRate;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingRules;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** A small market written out by hand: every leg takes ten minutes, prices are in whole aUEC. */
final class HandMadeMarket {

  static final int LEG = 600;
  private static final long HUNDREDTHS = 100;

  private final Map<UUID, RouteTerminal> terminals = new HashMap<>();
  private final Map<UUID, RouteCommodity> commodities = new HashMap<>();
  private final List<RouteOffer> offers = new ArrayList<>();
  private LoadingRules loading = loading(new BoxRate(0, Map.of(1, 0.0)));
  private int safetyMargin;

  /** Automatic loading takes 100 s and 1 s per SCU, a dock 300 s. */
  private static LoadingRules loading(BoxRate fee) {
    return new LoadingRules(
        new BoxRate(100, Map.of(1, 1.0)), new BoxRate(100, Map.of(1, 1.0)), fee, false, 20, 300);
  }

  /** Numbers the ids of terminals, places and commodities, so that they sort like the numbers. */
  static UUID id(int number) {
    return new UUID(0, number);
  }

  /** Lets the terminals ask for automatic loading. */
  HandMadeMarket asks(BoxRate fee) {
    loading = loading(fee);
    return this;
  }

  /** Lets routes be planned with a safety margin in percent. */
  HandMadeMarket safetyMargin(int percent) {
    safetyMargin = percent;
    return this;
  }

  /** Adds a terminal that takes 1 SCU boxes only. */
  HandMadeMarket terminal(int number, int place, LoadingMode mode) {
    return terminal(number, place, mode, 1);
  }

  HandMadeMarket terminal(int number, int place, LoadingMode mode, int largestBox) {
    terminals.put(
        id(number),
        new RouteTerminal(
            id(number),
            null,
            id(place),
            LocationKind.CITY,
            Set.of(mode),
            largestBox,
            true,
            true,
            true));
    return this;
  }

  HandMadeMarket sells(int terminal, int commodity, long price, int stock) {
    return offer(terminal, commodity, TradeSide.PURCHASE, price, stock, true, Instant.EPOCH);
  }

  HandMadeMarket buys(int terminal, int commodity, long price, @Nullable Integer demand) {
    return offer(terminal, commodity, TradeSide.SALE, price, demand, true, Instant.EPOCH);
  }

  HandMadeMarket offer(
      int terminal,
      int commodity,
      TradeSide side,
      long price,
      @Nullable Integer scu,
      boolean likely,
      Instant reportedAt) {
    commodities.putIfAbsent(
        id(commodity), new RouteCommodity(id(commodity), Set.of(), false, Set.of()));
    offers.add(
        new RouteOffer(
            id(terminal),
            id(commodity),
            side,
            price * HUNDREDTHS,
            scu,
            TradePriceAge.FRESH,
            likely,
            reportedAt));
    return this;
  }

  RouteSnapshot snapshot() {
    return new RouteSnapshot(
        Set.of(),
        terminals,
        Set.of(),
        commodities,
        loading,
        offers.stream().map(offer -> offer.withSafetyMargin(safetyMargin)).toList(),
        RouteRatings.NONE);
  }

  static LegTimes legs() {
    return (_, _) -> LEG;
  }
}
