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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.StopOffers;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A terminal a route may stop at, with what the request lets it trade there.
 *
 * @param terminal the terminal
 * @param marked whether it is a stop only because the member named it (REQ-TRADE-024)
 * @param purchases the rows the route can buy from, by the commodity's number
 * @param sales the rows the route can sell to, by the commodity's number
 * @param offers the same rows laid out for the cargo planner
 */
public record StopCandidate(
    @NotNull RouteTerminal terminal,
    boolean marked,
    @NotNull @Unmodifiable Map<Integer, RouteOffer> purchases,
    @NotNull @Unmodifiable Map<Integer, RouteOffer> sales,
    @NotNull StopOffers offers) {

  /** Copies the maps. */
  public StopCandidate {
    purchases = Map.copyOf(purchases);
    sales = Map.copyOf(sales);
  }

  /**
   * Lays the rows out.
   *
   * @param terminal the terminal
   * @param marked whether it is a stop only because the member named it
   * @param purchases the rows the route can buy from, by the commodity's number
   * @param sales the rows the route can sell to, by the commodity's number
   * @param runs how often the route is to be flown on this stock and demand
   * @return the candidate
   */
  @NotNull
  static StopCandidate of(
      @NotNull RouteTerminal terminal,
      boolean marked,
      @NotNull Map<Integer, RouteOffer> purchases,
      @NotNull Map<Integer, RouteOffer> sales,
      int runs) {
    List<StopOffers.Purchase> bought =
        purchases.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .map(row ->
                new StopOffers.Purchase(
                    row.getKey(), row.getValue().price(), perRun(row.getValue(), runs)))
            .toList();
    List<StopOffers.Sale> sold =
        sales.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .map(row ->
                new StopOffers.Sale(
                    row.getKey(), row.getValue().price(), perRun(row.getValue(), runs)))
            .toList();
    return new StopCandidate(terminal, marked, purchases, sales, new StopOffers(bought, sold));
  }

  /**
   * Returns the row a planned purchase uses.
   *
   * @param commodity the commodity's number
   * @return the row
   */
  @NotNull
  RouteOffer purchaseOf(int commodity) {
    return Objects.requireNonNull(purchases.get(commodity), "a planned purchase has a row");
  }

  /**
   * Returns the row a planned sale uses.
   *
   * @param commodity the commodity's number
   * @return the row
   */
  @NotNull
  RouteOffer saleOf(int commodity) {
    return Objects.requireNonNull(sales.get(commodity), "a planned sale has a row");
  }

  /**
   * Returns what one run may trade of a row (REQ-TRADE-036).
   *
   * @param offer the row
   * @param runs how often the route is to be flown
   * @return the SCU, {@link StopOffers#UNKNOWN_DEMAND} for a row that states none
   */
  static int perRun(@NotNull RouteOffer offer, int runs) {
    Integer scu = offer.scu();
    return scu == null ? StopOffers.UNKNOWN_DEMAND : scu / runs;
  }
}
