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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceRange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteChangeLine;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLegSection;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.travel.api.ClosureReason;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One computed route (REQ-TXCH-013). Money is whole aUEC, a time is whole seconds. A figure without
 * the word "cautious" is the expected one.
 *
 * @param index its index in the result, 0 for the best
 * @param profit the profit
 * @param duration how long it takes
 * @param profitPerHour the profit per hour, or {@code null} without a duration
 * @param capital the money it needs at the start, at the cautious prices
 * @param revenue what it sells for
 * @param cautious what it earns with the safety margin
 * @param runsCovered how many planned runs the stock covers, or {@code null} when unknown
 * @param oldestPriceAt when its oldest price was reported
 * @param roundTrip whether its last stop is the return to the first
 * @param stops its stops in order
 * @param legs the flights between them
 * @param lots the cargo plan
 * @param ships the share of each ship, in the order of the job's ships
 * @param marks the sold-out marks it was planned with
 * @param removedTerminalBts the terminals edited out of it
 * @param missingForcedTerminalBts the forced terminals it does not visit
 * @param change what an edit step changed, or {@code null} when it is no edit
 */
public record ExchangeTradeRouteDto(
    int index,
    long profit,
    @NotNull ExchangeTradeDurationDto duration,
    @Nullable Long profitPerHour,
    long capital,
    long revenue,
    @NotNull ExchangeTradeCautiousDto cautious,
    @Nullable Integer runsCovered,
    @Nullable Instant oldestPriceAt,
    boolean roundTrip,
    @NotNull List<ExchangeTradeStopDto> stops,
    @NotNull List<ExchangeTradeLegDto> legs,
    @NotNull List<ExchangeTradeLotDto> lots,
    @NotNull List<ExchangeTradeShipShareDto> ships,
    @NotNull List<ExchangeTradeMarkDto> marks,
    @NotNull List<UUID> removedTerminalBts,
    @NotNull List<UUID> missingForcedTerminalBts,
    @Nullable ExchangeTradeChangeDto change) {

  /**
   * What some cargo earns with the safety margin of its request (REQ-TRADE-200).
   *
   * @param profit the profit
   * @param revenue what it sells for
   * @param profitPerHour the profit per hour, or {@code null} without a duration
   */
  public record ExchangeTradeCautiousDto(long profit, long revenue, @Nullable Long profitPerHour) {}

  /**
   * A time and how sure it is.
   *
   * @param seconds the whole seconds, or {@code null} when unknown
   * @param estimated whether it rests on an estimate
   * @param reasons why it is estimated or unknown
   */
  public record ExchangeTradeDurationDto(
      @Nullable Long seconds, boolean estimated, @NotNull List<String> reasons) {}

  /**
   * A stop.
   *
   * @param terminal its terminal
   * @param place its place
   * @param starSystemName its star system, or {@code null} when unknown
   * @param locationKind the kind of place
   * @param danger how dangerous members rate the place
   * @param bugs how buggy members rate the terminal
   * @param markers what sets it apart
   * @param violations the filters it fails
   * @param trades what is bought and sold there
   * @param overheadSeconds the overhead of a stop
   * @param surchargeSeconds the convoy surcharge
   * @param loadingSeconds the loading time
   * @param estimates what its times are estimated from
   * @param loadingModes how the ships load and unload there
   * @param autoLoadFee what the terminal asks for loading and unloading on its own, no part of the
   *     profit, or {@code null} without such a job
   */
  public record ExchangeTradeStopDto(
      @NotNull ExchangeTradeNamedDto terminal,
      @NotNull ExchangeTradePlaceDto place,
      @Nullable String starSystemName,
      @NotNull LocationKind locationKind,
      @Nullable ExchangeTradeRatingDto danger,
      @Nullable ExchangeTradeRatingDto bugs,
      @NotNull List<ExchangeTradeStopMarker> markers,
      @NotNull List<StopViolation> violations,
      @NotNull List<ExchangeTradeDealDto> trades,
      long overheadSeconds,
      long surchargeSeconds,
      long loadingSeconds,
      @NotNull List<String> estimates,
      @NotNull List<String> loadingModes,
      @Nullable Long autoLoadFee) {}

  /** What sets a stop apart (REQ-TXCH-016). */
  public enum ExchangeTradeStopMarker {
    /** An edit put it on the route. */
    INSERTED,
    /** An optimisation keeps it. */
    PINNED,
    /** It fails a filter of the request. */
    FAILS_FILTER
  }

  /**
   * A purchase or sale at a stop.
   *
   * @param commodity the commodity
   * @param side whether it is bought or sold
   * @param scu the amount of all ships, in SCU
   * @param scuPerShip the amount of each ship
   * @param price the expected price of one SCU
   * @param cautiousPrice that price made worse by the safety margin
   * @param lastPrice the price of one SCU last reported when the route was computed
   * @param priceRange between which prices it moved, or {@code null} without the offer
   * @param offeredScu the stock or demand, or {@code null} when unknown
   * @param priceAge how old the price is
   * @param priceReportedAt when the price was reported
   * @param likely whether the offer is probably available
   * @param availability how reliable members rate the offer
   */
  public record ExchangeTradeDealDto(
      @NotNull ExchangeTradeNamedDto commodity,
      @NotNull TradeSide side,
      int scu,
      @NotNull List<Integer> scuPerShip,
      long price,
      long cautiousPrice,
      long lastPrice,
      @Nullable ExchangeTradePriceRangeDto priceRange,
      @Nullable Integer offeredScu,
      @NotNull TradePriceAge priceAge,
      @NotNull Instant priceReportedAt,
      boolean likely,
      @Nullable ExchangeTradeRatingDto availability) {}

  /**
   * Between which prices an offer moved since the last patch; a hint, no part of any figure
   * (REQ-TRADE-199).
   *
   * @param state what is known
   * @param low the lowest price of one SCU, or {@code null} while the state is unknown
   * @param high the highest price of one SCU, or {@code null} while the state is unknown
   * @param beforePatch whether the last report is from before the patch
   */
  public record ExchangeTradePriceRangeDto(
      @NotNull TradePriceRange.State state,
      @Nullable Long low,
      @Nullable Long high,
      boolean beforePatch) {}

  /**
   * The flight from one stop to the next.
   *
   * @param duration how long it takes
   * @param metres how far it is, or {@code null} when unknown
   * @param path the places it passes, gateways included
   * @param sections its parts
   * @param detour the way around closed connections, or {@code null} on the direct way
   */
  public record ExchangeTradeLegDto(
      @NotNull ExchangeTradeDurationDto duration,
      @Nullable Long metres,
      @NotNull List<ExchangeTradePlaceDto> path,
      @NotNull List<ExchangeTradeLegSectionDto> sections,
      @Nullable ExchangeTradeDetourDto detour) {}

  /**
   * A part of a flight.
   *
   * @param kind how it is flown
   * @param metres how far it is
   * @param tunnel the jump tunnel of a crossing, or {@code null}
   */
  public record ExchangeTradeLegSectionDto(
      @NotNull TradeRouteLegSection.Kind kind,
      long metres,
      @Nullable ExchangeTradeTunnelDto tunnel) {}

  /**
   * A jump tunnel in the direction it is flown.
   *
   * @param fromSystemName the star system it leaves
   * @param toSystemName the star system it enters
   */
  public record ExchangeTradeTunnelDto(
      @NotNull String fromSystemName, @NotNull String toSystemName) {}

  /**
   * A way around closed connections.
   *
   * @param closed the connections on the direct way that are closed
   * @param extraSeconds the time it adds, or {@code null} when unknown
   * @param extraMetres the distance it adds
   */
  public record ExchangeTradeDetourDto(
      @NotNull List<ExchangeTradeClosureDto> closed,
      @Nullable Long extraSeconds,
      long extraMetres) {}

  /**
   * A closed connection.
   *
   * @param tunnel the connection
   * @param reason why it is closed
   */
  public record ExchangeTradeClosureDto(
      @NotNull ExchangeTradeTunnelDto tunnel, @NotNull ClosureReason reason) {}

  /**
   * Cargo bought at one stop and sold at another.
   *
   * @param commodityBt the commodity
   * @param buyStop the index of the stop that sells it
   * @param sellStop the index of the stop that buys it
   * @param scuPerShip the amount of each ship
   * @param purchasePrice the purchase price of one SCU
   * @param salePrice the sale price of one SCU
   */
  public record ExchangeTradeLotDto(
      @NotNull UUID commodityBt,
      int buyStop,
      int sellStop,
      @NotNull List<Integer> scuPerShip,
      long purchasePrice,
      long salePrice) {}

  /**
   * The share of one ship.
   *
   * @param shipTypeBt its ship type
   * @param capital the money it needs at the start, at the cautious prices
   * @param revenue what it sells for
   * @param profit its profit
   * @param profitPerHour its profit per hour, or {@code null} without a duration
   * @param cautious what it earns with the safety margin
   */
  public record ExchangeTradeShipShareDto(
      @NotNull UUID shipTypeBt,
      long capital,
      long revenue,
      long profit,
      @Nullable Long profitPerHour,
      @NotNull ExchangeTradeCautiousDto cautious) {}

  /**
   * An offer the member found sold out.
   *
   * @param terminalBt the terminal
   * @param commodityBt the commodity
   * @param side the side of the offer
   * @param remainingScu what is left of it
   */
  public record ExchangeTradeMarkDto(
      @NotNull UUID terminalBt,
      @NotNull UUID commodityBt,
      @NotNull TradeSide side,
      int remainingScu) {}

  /**
   * What an edit step changed (REQ-TXCH-016).
   *
   * @param keptPlan whether the plan was kept and only checked again
   * @param before the figures before
   * @param lines the buy-sell paths
   */
  public record ExchangeTradeChangeDto(
      boolean keptPlan,
      @NotNull ExchangeTradeFiguresDto before,
      @NotNull List<ExchangeTradeChangeLineDto> lines) {}

  /**
   * The figures of a route.
   *
   * @param profit the profit
   * @param seconds how long it takes, or {@code null} when unknown
   * @param profitPerHour the profit per hour, or {@code null} without a duration
   * @param profitPerShip the profit of each ship
   * @param cautiousProfitPerShip each ship's profit with the safety margin, in the same order
   * @param cautious what the route earns with the safety margin
   */
  public record ExchangeTradeFiguresDto(
      long profit,
      @Nullable Long seconds,
      @Nullable Long profitPerHour,
      @NotNull List<Long> profitPerShip,
      @NotNull List<Long> cautiousProfitPerShip,
      @NotNull ExchangeTradeCautiousDto cautious) {}

  /**
   * A buy-sell path before and after an edit.
   *
   * @param status what became of it
   * @param commodity the commodity
   * @param buyTerminal where it is bought
   * @param sellTerminal where it is sold
   * @param scuBefore the amount before
   * @param scuAfter the amount after
   * @param scuPerShipBefore the amount of each ship before
   * @param scuPerShipAfter the amount of each ship after
   */
  public record ExchangeTradeChangeLineDto(
      @NotNull TradeRouteChangeLine.Status status,
      @NotNull ExchangeTradeNamedDto commodity,
      @NotNull ExchangeTradeNamedDto buyTerminal,
      @NotNull ExchangeTradeNamedDto sellTerminal,
      int scuBefore,
      int scuAfter,
      @NotNull List<Integer> scuPerShipBefore,
      @NotNull List<Integer> scuPerShipAfter) {}
}
