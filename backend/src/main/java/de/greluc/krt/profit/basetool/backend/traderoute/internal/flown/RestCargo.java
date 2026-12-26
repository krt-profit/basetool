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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flown;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.Underway;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Finds the cargo of a plan that a flight can still carry: what a ship did not load at a done stop
 * is not aboard, and what it sold is gone.
 */
final class RestCargo {

  private final FlightState state;
  private final DoneCargo done;
  private final int openStop;
  private final List<UUID> terminals;
  private final List<PlannedTrade> present;

  /**
   * Reads a flight.
   *
   * @param state the flight
   * @param done its ticked loading jobs
   */
  RestCargo(@NotNull FlightState state, @NotNull DoneCargo done) {
    this.state = state;
    this.done = done;
    this.openStop = state.position().openStop();
    this.terminals = state.route().stops().stream().map(TradeRouteStop::terminalId).toList();
    this.present = PlannedTrade.of(state.route());
  }

  /**
   * Lists the trades of a plan that are still to come. The cargo aboard goes first where the
   * present route takes it, then to the other trades it was bought for.
   *
   * @param plan the plan; a terminal that is no stop any more counts as still ahead
   * @return the trades, those of the cargo aboard bought at {@link Underway#ABOARD}
   */
  @NotNull
  @Unmodifiable
  List<PlannedTrade> of(@NotNull List<PlannedTrade> plan) {
    List<Integer> ships = IntStream.range(0, state.ships().size()).boxed().toList();
    List<Map<UUID, ShipAccount.Stock>> holds =
        state.done().ships().stream().map(ShipAccount::aboard).toList();
    int[][] aboard = new int[plan.size()][ships.size()];
    for (int ship : ships) {
      holds
          .get(ship)
          .forEach((commodity, stock) -> load(plan, ship, commodity, stock.scu(), aboard));
    }
    return IntStream.range(0, plan.size())
        .boxed()
        .flatMap(number -> {
          PlannedTrade trade = plan.get(number);
          return Stream.of(
              new PlannedTrade(
                  trade.commodityId(),
                  Underway.ABOARD,
                  trade.sellTerminalId(),
                  ships.stream().map(ship -> aboard[number][ship]).toList()),
              new PlannedTrade(
                  trade.commodityId(),
                  trade.buyTerminalId(),
                  trade.sellTerminalId(),
                  ships.stream().map(ship -> ashore(trade, ship)).toList()));
        })
        .filter(trade -> trade.scu() > 0)
        .toList();
  }

  /** Shares what a ship holds of a commodity out to the trades it was bought for. */
  private void load(
      @NotNull List<PlannedTrade> plan,
      int ship,
      @NotNull UUID commodity,
      int scu,
      int @NotNull [][] aboard) {
    List<Integer> loaded = new ArrayList<>();
    for (int number = 0; number < plan.size(); number++) {
      PlannedTrade trade = plan.get(number);
      if (trade.commodityId().equals(commodity)
          && isDone(trade, ship, TradeSide.PURCHASE)
          && !isOver(trade, ship)) {
        loaded.add(number);
      }
    }
    int left = scu;
    for (int number : loaded) {
      int taken =
          Math.min(
              left, Math.min(scuOf(plan.get(number), ship), presentScu(plan.get(number), ship)));
      aboard[number][ship] = taken;
      left -= taken;
    }
    for (int number : loaded) {
      int more = Math.min(left, scuOf(plan.get(number), ship) - aboard[number][ship]);
      aboard[number][ship] += more;
      left -= more;
    }
  }

  private int presentScu(@NotNull PlannedTrade trade, int ship) {
    return present.stream()
        .filter(trade::isLike)
        .findFirst()
        .map(now -> scuOf(now, ship))
        .orElse(0);
  }

  private int ashore(@NotNull PlannedTrade trade, int ship) {
    boolean ahead =
        stopOf(trade, TradeSide.PURCHASE) >= openStop || !terminals.contains(trade.buyTerminalId());
    return ahead && !isDone(trade, ship, TradeSide.PURCHASE) && !isOver(trade, ship)
        ? scuOf(trade, ship)
        : 0;
  }

  /** Whether the stop of the sale lies behind the convoy or the ship has sold there. */
  private boolean isOver(@NotNull PlannedTrade trade, int ship) {
    return (terminals.contains(trade.sellTerminalId()) && stopOf(trade, TradeSide.SALE) < openStop)
        || isDone(trade, ship, TradeSide.SALE);
  }

  private boolean isDone(@NotNull PlannedTrade trade, int ship, @NotNull TradeSide side) {
    return done.isTicked(new FlownTrade.Key(stopOf(trade, side), ship, trade.commodityId(), side));
  }

  /** Finds the stop of a side; a round trip sells at its first terminal only on its return. */
  private int stopOf(@NotNull PlannedTrade trade, @NotNull TradeSide side) {
    return side == TradeSide.PURCHASE
        ? terminals.indexOf(trade.buyTerminalId())
        : terminals.lastIndexOf(trade.sellTerminalId());
  }

  private static int scuOf(@NotNull PlannedTrade trade, int ship) {
    return trade.scuPerShip().get(ship);
  }
}
