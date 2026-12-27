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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.LegTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.WantedLot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.PlannedTrade;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The stops of a route in flying order.
 *
 * @param terminalIds the terminals, each once; only the rest of a round trip that has not left its
 *     first stop names that one again as its last
 * @param roundTrip whether the route ends at the first of them
 */
record StopSequence(@NotNull @Unmodifiable List<UUID> terminalIds, boolean roundTrip) {

  /** Copies the list. */
  StopSequence {
    terminalIds = List.copyOf(terminalIds);
  }

  @NotNull
  static StopSequence of(@NotNull TradeRoute route) {
    return new StopSequence(
        route.ownStops().stream().map(TradeRouteStop::terminalId).toList(), route.roundTrip());
  }

  /**
   * Finds the landings at which a trade can take place.
   *
   * @param trade the trade
   * @return the cargo, or nothing when a terminal is not a stop or the sale comes before the
   *     purchase
   */
  @NotNull
  Optional<WantedLot> place(@NotNull PlannedTrade trade) {
    int buyStop = terminalIds.indexOf(trade.buyTerminalId());
    int sellStop = terminalIds.lastIndexOf(trade.sellTerminalId());
    if (roundTrip && sellStop == 0) {
      sellStop = terminalIds.size();
    }
    return buyStop < 0 || sellStop <= buyStop
        ? Optional.empty()
        : Optional.of(new WantedLot(trade.commodityId(), buyStop, sellStop, trade.scuPerShip()));
  }

  /** Places every trade that can take place. */
  @NotNull
  List<WantedLot> place(@NotNull List<PlannedTrade> trades) {
    return trades.stream().flatMap(trade -> place(trade).stream()).toList();
  }

  /**
   * Places the trades on a route with one more stop.
   *
   * @param position the position of that stop
   * @param trades the trades
   * @return the cargo at the landings of the longer route
   */
  @NotNull
  List<WantedLot> placeAround(int position, @NotNull List<PlannedTrade> trades) {
    return place(trades).stream().map(lot -> lot.withStopAt(position)).toList();
  }

  /** Returns the terminal of a landing. */
  @NotNull
  UUID terminalAt(int landing) {
    return terminalIds.get(landing % terminalIds.size());
  }

  /** Whether every leg can be flown. */
  boolean isOpen(@NotNull LegTimes legs) {
    return IntStream.range(1, terminalIds.size() + (roundTrip ? 1 : 0))
        .noneMatch(landing ->
            legs.seconds(terminalAt(landing - 1), terminalAt(landing)) == LegTimes.UNREACHABLE);
  }
}
