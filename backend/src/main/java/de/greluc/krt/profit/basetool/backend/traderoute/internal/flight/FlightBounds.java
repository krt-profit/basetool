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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightLedger;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightState;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.ShipAccount;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** The bounds of what a ship can trade (REQ-TRADE-139). */
final class FlightBounds {

  private FlightBounds() {}

  /**
   * Refuses a state in which a ship sold what it had not aboard, or has more aboard than it holds
   * or more spent than it had.
   *
   * @param after the flight with the changed job
   * @param changed the job
   * @throws TradeRouteProblemException when the ship cannot be in that state
   */
  static void requireFits(@NotNull FlightState after, FlownTrade.@NotNull Key changed) {
    int ship = changed.ship();
    if (after.jobs().stream()
        .filter(job -> job.isTicked() && job.key().ship() == ship)
        .filter(job -> job.key().side() == TradeSide.SALE)
        .anyMatch(sale -> soldScu(sale) > aboardBefore(sale, after))) {
      throw outOfBounds("error.traderoute.flight.sale");
    }
    int aboard =
        after.done().ships().get(ship).aboard().values().stream()
            .mapToInt(ShipAccount.Stock::scu)
            .sum();
    Long cash = after.cashAtHand().get(ship);
    if (aboard > after.ships().get(ship).values().scu() || (cash != null && cash < 0)) {
      throw outOfBounds("error.traderoute.flight.purchase");
    }
  }

  private static int soldScu(@NotNull FlownTrade sale) {
    return sale.actual() == null ? 0 : sale.actual().scu();
  }

  private static int aboardBefore(@NotNull FlownTrade sale, @NotNull FlightState state) {
    FlownTrade.Key key = sale.key();
    List<FlownTrade> earlier =
        state.jobs().stream().filter(job -> job.key().stop() < key.stop()).toList();
    return FlightLedger.ofDone(earlier, state.ships().size())
        .ships()
        .get(key.ship())
        .aboard()
        .getOrDefault(key.commodityId(), new ShipAccount.Stock(0, 0))
        .scu();
  }

  @NotNull
  private static TradeRouteProblemException outOfBounds(@NotNull String messageKey) {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_TICK_OUT_OF_BOUNDS, messageKey);
  }
}
