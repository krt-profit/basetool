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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.deviation;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCommodityFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteData;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.OfferAdmission;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Tells what a terminal sells and buys today, less what the member found missing. */
public final class MarketToday {

  private final Set<UUID> terminals;
  private final Map<Place, RouteOffer> offers;
  private final OfferAdmission admission;
  private final int runs;

  /**
   * Reads the market.
   *
   * @param data today's data
   * @param now the time to judge the prices by
   * @param marks what the member found sold out or unwanted
   * @param request the route's request, for its filters and planned runs
   */
  public MarketToday(
      @NotNull RouteData data,
      @NotNull Instant now,
      @NotNull List<RouteMark> marks,
      @NotNull RouteRequest request) {
    this(data, now, marks, request.commodities(), request.offers(), request.plannedRuns());
  }

  private MarketToday(
      @NotNull RouteData data,
      @NotNull Instant now,
      @NotNull List<RouteMark> marks,
      @NotNull RouteCommodityFilters commodityFilters,
      @NotNull RouteOfferFilters offerFilters,
      int plannedRuns) {
    admission =
        new OfferAdmission(
            commodityFilters,
            offerFilters,
            data.catalogue().commodities().values(),
            Set.of(),
            data.ratings());
    runs = plannedRuns;
    terminals = data.catalogue().terminals().keySet();
    offers =
        data.everyOfferAt(now, marks).stream()
            .collect(
                Collectors.toMap(
                    offer -> new Place(offer.terminalId(), offer.commodityId(), offer.side()),
                    Function.identity()));
  }

  /**
   * Reads the market for the comparison of several routes, whatever their requests.
   *
   * @param data today's data
   * @param now the time to judge the prices by
   * @return the market with a fresh form's filters
   */
  @NotNull
  public static MarketToday ofEveryOffer(@NotNull RouteData data, @NotNull Instant now) {
    return new MarketToday(
        data, now, List.of(), RouteCommodityFilters.DEFAULT, RouteOfferFilters.DEFAULT, 1);
  }

  /**
   * Whether a route may still stop at a terminal.
   *
   * @param terminalId the terminal
   * @return {@code false} when it is missing or disabled
   */
  boolean hasTerminal(@NotNull UUID terminalId) {
    return terminals.contains(terminalId);
  }

  /**
   * Finds the offer a planned trade uses.
   *
   * @param terminalId the terminal of the trade
   * @param trade the trade
   * @return the offer, an expired one included, or {@code null} when nothing is left of it
   */
  @Nullable
  RouteOffer find(@NotNull UUID terminalId, @NotNull TradeRouteTrade trade) {
    return find(terminalId, trade.commodityId(), trade.side());
  }

  /**
   * Finds one side of a commodity at a terminal.
   *
   * @param terminalId the terminal
   * @param commodityId the commodity
   * @param side the side
   * @return the offer, an expired one included, or {@code null} when nothing is left of it
   */
  @Nullable
  RouteOffer find(@NotNull UUID terminalId, @NotNull UUID commodityId, @NotNull TradeSide side) {
    return offers.get(new Place(terminalId, commodityId, side));
  }

  /**
   * Whether the member's own filters let the route use an offer.
   *
   * @param offer an offer of this market
   * @return {@code false} when a commodity or offer filter keeps it out
   */
  boolean admits(@NotNull RouteOffer offer) {
    return admission.admits(offer);
  }

  /**
   * Tells how much one run may trade.
   *
   * @param offer an offer of this market
   * @return the SCU, or {@code null} when the demand is unknown
   */
  @Nullable
  Integer scuPerRun(@NotNull RouteOffer offer) {
    return offer.scuPerRun(runs);
  }

  private record Place(
      @NotNull UUID terminalId, @NotNull UUID commodityId, @NotNull TradeSide side) {}
}
