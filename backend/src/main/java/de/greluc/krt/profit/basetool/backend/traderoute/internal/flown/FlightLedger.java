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

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToLongFunction;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The books of a flight (REQ-TRADE-139, REQ-TRADE-142). A sale costs what its ship paid for the
 * commodity on average; what a skipped purchase would have brought is not there to be sold.
 *
 * @param ships the account of each ship
 */
public record FlightLedger(@NotNull @Unmodifiable List<ShipAccount> ships) {

  /** A ship sells at a stop before it buys. */
  static final Comparator<FlownTrade> FLYING_ORDER =
      Comparator.<FlownTrade>comparingInt(job -> job.key().stop())
          .thenComparing(job -> job.key().side() == TradeSide.PURCHASE)
          .thenComparing(job -> job.key().commodityId());

  /** Copies the list. */
  public FlightLedger {
    ships = List.copyOf(ships);
  }

  /**
   * Books what was traded so far.
   *
   * @param jobs the loading jobs
   * @param ships how many ships fly
   * @return the books as they stand
   */
  @NotNull
  public static FlightLedger ofDone(@NotNull List<FlownTrade> jobs, int ships) {
    return booked(jobs.stream().filter(FlownTrade::isTicked).toList(), ships);
  }

  /**
   * Books what was traded and what is still planned.
   *
   * @param jobs the loading jobs
   * @param ships how many ships fly
   * @param openStop the first stop whose unticked jobs can still be done
   * @return the books as they will stand at the end of the route
   */
  @NotNull
  public static FlightLedger ofAll(@NotNull List<FlownTrade> jobs, int ships, int openStop) {
    return booked(
        jobs.stream().filter(job -> job.isTicked() || job.key().stop() >= openStop).toList(),
        ships);
  }

  @NotNull
  private static FlightLedger booked(@NotNull List<FlownTrade> jobs, int ships) {
    List<FlownTrade> inOrder = jobs.stream().sorted(FLYING_ORDER).toList();
    return new FlightLedger(
        IntStream.range(0, ships)
            .mapToObj(ship ->
                accountOf(inOrder.stream().filter(job -> job.key().ship() == ship).toList()))
            .toList());
  }

  @NotNull
  private static ShipAccount accountOf(@NotNull List<FlownTrade> jobs) {
    ShipAccount.Sales earned = ShipAccount.Sales.NONE;
    ShipAccount.Sales planned = ShipAccount.Sales.NONE;
    long cash = 0;
    long peakOutlay = 0;
    Map<UUID, ShipAccount.Stock> aboard = new HashMap<>();
    for (FlownTrade job : jobs) {
      UUID commodity = job.key().commodityId();
      ShipAccount.Stock stock = aboard.getOrDefault(commodity, ShipAccount.Stock.NONE);
      if (job.key().side() == TradeSide.PURCHASE) {
        aboard.put(commodity, stock.plus(job.scu(), job.price()));
        cash -= job.scu() * job.price();
        peakOutlay = Math.max(peakOutlay, -cash);
        continue;
      }
      int sold = Math.min(job.scu(), stock.scu());
      ShipAccount.Sales sale = new ShipAccount.Sales(sold * job.price(), stock.costOf(sold));
      aboard.put(commodity, stock.minus(sold));
      cash += sale.revenue();
      if (job.isTicked()) {
        earned = earned.plus(sale);
      } else {
        planned = planned.plus(sale);
      }
    }
    aboard.values().removeIf(stock -> stock.scu() == 0);
    return new ShipAccount(earned, planned, cash, peakOutlay, aboard);
  }

  /**
   * Adds up the margin of the ticked sales.
   *
   * @return the earned profit
   */
  public long earned() {
    return sum(ship -> ship.earned().profit());
  }

  /**
   * Adds up the margin of the sales still to come.
   *
   * @return the planned profit
   */
  public long planned() {
    return sum(ship -> ship.planned().profit());
  }

  /**
   * Adds up what the cargo aboard cost.
   *
   * @return its purchase value
   */
  public long aboardCost() {
    return sum(ship -> ship.aboard().values().stream().mapToLong(ShipAccount.Stock::cost).sum());
  }

  private long sum(@NotNull ToLongFunction<ShipAccount> amount) {
    return ships.stream().mapToLong(amount).sum();
  }
}
