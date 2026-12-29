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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteListDto.ExchangeSavedTradeShipsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteListDto.ExchangeSavedTradeStopDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeNamedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradePlaceDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRatingDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeCautiousDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeChangeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeChangeLineDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeClosureDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeDealDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeDetourDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeDurationDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeFiguresDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeLegDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeLegSectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeLotDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeMarkDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradePriceRangeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeShipShareDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeStopDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeStopMarker;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeTunnelDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.CautiousEarnings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingShare;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteChange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteChangeLine;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDetour;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteFigures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLeg;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLegSection;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLot;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoutePriceRange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteShare;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTunnel;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Maps a computed route to the exchange's form (REQ-TXCH-005, REQ-TXCH-013): codes, whole seconds
 * and whole aUEC.
 */
@RequiredArgsConstructor
final class TradeRouteMapper {

  /** The reason of a ship whose type's hold stands in for its own. */
  private static final String ESTIMATED_HOLD = "CARGO_GRID_CAPACITY";

  private final TradeRouteNames names;

  /**
   * Maps a route.
   *
   * @param index its index in the result
   * @param route the route
   * @param ships the ships it was computed for
   * @return the route for a client
   */
  @NotNull
  ExchangeTradeRouteDto route(
      int index, @NotNull TradeRoute route, @NotNull List<RouteJobShip> ships) {
    List<ExchangeTradeShipShareDto> shares =
        route.ships().stream().map(TradeRouteMapper::share).toList();
    long capital =
        shares.isEmpty()
            ? requiredCapital(route.capital())
            : shares.stream().mapToLong(ExchangeTradeShipShareDto::capital).sum();
    return new ExchangeTradeRouteDto(
        index,
        auec(route.profit()),
        duration(route, ships),
        auecOrNull(route.profitPerHour()),
        capital,
        auec(route.revenue()),
        cautious(route.cautious()),
        route.runsCovered(),
        route.oldestPriceAt(),
        route.roundTrip(),
        route.stops().stream().map(this::stop).toList(),
        route.legs().stream().map(this::leg).toList(),
        route.lots().stream().map(TradeRouteMapper::lot).toList(),
        shares,
        route.marks().stream().map(TradeRouteMapper::mark).toList(),
        sorted(route.removedTerminalIds()),
        sorted(route.missingForcedTerminalIds()),
        route.change() == null ? null : change(route.change()));
  }

  @NotNull
  private static ExchangeTradeShipShareDto share(@NotNull TradeRouteShare ship) {
    return new ExchangeTradeShipShareDto(
        ship.shipTypeId(),
        requiredCapital(ship.capital()),
        auec(ship.revenue()),
        auec(ship.profit()),
        auecOrNull(ship.profitPerHour()),
        cautious(ship.cautious()));
  }

  /** Each ship must cover its own peak outlay with whole aUEC. */
  private static long requiredCapital(@NotNull BigDecimal amount) {
    return amount.setScale(0, RoundingMode.CEILING).longValueExact();
  }

  /**
   * Maps the stop sequence of a route.
   *
   * @param route the route
   * @return its stops in order
   */
  @NotNull
  @Unmodifiable
  List<ExchangeSavedTradeStopDto> sequence(@NotNull TradeRoute route) {
    return route.stops().stream()
        .map(stop -> new ExchangeSavedTradeStopDto(terminal(stop), placeOf(stop)))
        .toList();
  }

  /**
   * Counts ships by their type.
   *
   * @param ships one entry per ship
   * @return the types in the order of their first ship
   */
  @NotNull
  @Unmodifiable
  static List<ExchangeSavedTradeShipsDto> shipsByType(@NotNull List<RouteJobShip> ships) {
    Map<UUID, Integer> counts = new LinkedHashMap<>();
    ships.forEach(ship -> counts.merge(ship.shipTypeId(), 1, Integer::sum));
    return counts.entrySet().stream()
        .map(type -> new ExchangeSavedTradeShipsDto(type.getKey(), type.getValue()))
        .toList();
  }

  /**
   * Maps how long a route takes. It rests on the drives and the holds of the ships as well as on
   * its legs and stops (REQ-TRADE-016).
   *
   * @param route the route
   * @param ships the ships it was computed for
   * @return the duration with its reasons
   */
  @NotNull
  static ExchangeTradeDurationDto duration(
      @NotNull TradeRoute route, @NotNull List<RouteJobShip> ships) {
    Set<String> reasons = new TreeSet<>();
    if (route.seconds() == null) {
      route.legs().stream()
          .map(TradeRouteLeg::gap)
          .filter(Objects::nonNull)
          .map(Enum::name)
          .forEach(reasons::add);
      return new ExchangeTradeDurationDto(null, false, List.copyOf(reasons));
    }
    route.legs().forEach(leg -> reasons.addAll(codes(leg.estimates())));
    route.stops().forEach(stop -> reasons.addAll(codes(stop.estimates())));
    ships.forEach(ship -> reasons.addAll(estimates(ship.values())));
    return new ExchangeTradeDurationDto(
        seconds(route.seconds()), route.estimated() || !reasons.isEmpty(), List.copyOf(reasons));
  }

  @NotNull
  private static Set<String> estimates(@NotNull RouteShipValues values) {
    Set<String> reasons = new TreeSet<>();
    if (values.drive() != null) {
      reasons.addAll(codes(values.drive().estimates()));
    }
    if (values.scuEstimated()) {
      reasons.add(ESTIMATED_HOLD);
    }
    return reasons;
  }

  /**
   * Maps a stop.
   *
   * @param stop the stop
   * @return the stop for a client
   */
  @NotNull
  ExchangeTradeStopDto stop(@NotNull TradeRouteStop stop) {
    return new ExchangeTradeStopDto(
        terminal(stop),
        placeOf(stop),
        nameOrNull(stop.starSystemName()),
        stop.locationKind(),
        ratingOrNull(stop.danger()),
        ratingOrNull(stop.bugs()),
        markers(stop),
        stop.violations().stream().sorted().toList(),
        stop.trades().stream().map(this::deal).toList(),
        seconds(stop.overheadSeconds()),
        seconds(stop.surchargeSeconds()),
        seconds(stop.loadingSeconds()),
        codes(stop.estimates()),
        codes(stop.loadingModes()),
        stop.autoLoadFee());
  }

  /**
   * Names the terminal of a stop.
   *
   * @param stop the stop
   * @return its terminal
   */
  @NotNull
  ExchangeTradeNamedDto terminal(@NotNull TradeRouteStop stop) {
    return names.terminal(stop.terminalId(), stop.terminalName());
  }

  /**
   * Names the place of a stop.
   *
   * @param stop the stop
   * @return its place
   */
  @NotNull
  ExchangeTradePlaceDto placeOf(@NotNull TradeRouteStop stop) {
    return names.placeOf(
        stop.terminalId(),
        stop.placeId(),
        Objects.requireNonNullElse(stop.placeName(), stop.terminalName()));
  }

  @NotNull
  @Unmodifiable
  private static List<ExchangeTradeStopMarker> markers(@NotNull TradeRouteStop stop) {
    List<ExchangeTradeStopMarker> markers = new ArrayList<>();
    if (stop.inserted()) {
      markers.add(ExchangeTradeStopMarker.INSERTED);
    }
    if (stop.pinned()) {
      markers.add(ExchangeTradeStopMarker.PINNED);
    }
    if (!stop.violations().isEmpty()) {
      markers.add(ExchangeTradeStopMarker.FAILS_FILTER);
    }
    return List.copyOf(markers);
  }

  @NotNull
  private ExchangeTradeDealDto deal(@NotNull TradeRouteTrade trade) {
    return new ExchangeTradeDealDto(
        names.commodity(trade.commodityId(), trade.commodityName()),
        trade.side(),
        trade.scu(),
        trade.scuPerShip(),
        auec(trade.price()),
        auec(trade.cautiousPrice()),
        auec(trade.lastPrice()),
        trade.priceRange() == null ? null : range(trade.priceRange()),
        trade.offeredScu(),
        trade.age(),
        trade.reportedAt(),
        trade.likely(),
        ratingOrNull(trade.availability()));
  }

  @NotNull
  private static ExchangeTradePriceRangeDto range(@NotNull TradeRoutePriceRange range) {
    return new ExchangeTradePriceRangeDto(
        range.state(), auecOrNull(range.low()), auecOrNull(range.high()), range.beforePatch());
  }

  @NotNull
  private ExchangeTradeLegDto leg(@NotNull TradeRouteLeg leg) {
    return new ExchangeTradeLegDto(
        leg.seconds() == null
            ? new ExchangeTradeDurationDto(
                null, false, leg.gap() == null ? List.of() : List.of(leg.gap().name()))
            : new ExchangeTradeDurationDto(
                seconds(leg.seconds()), !leg.estimates().isEmpty(), codes(leg.estimates())),
        leg.metres() == null ? null : Math.round(leg.metres()),
        path(leg),
        leg.sections().stream().map(TradeRouteMapper::section).toList(),
        leg.detour() == null ? null : detour(leg.detour()));
  }

  @NotNull
  @Unmodifiable
  private List<ExchangeTradePlaceDto> path(@NotNull TradeRouteLeg leg) {
    List<ExchangeTradePlaceDto> path = new ArrayList<>();
    leg.points()
        .forEach(point -> {
          UUID object = point.starmapObjectId();
          ExchangeTradePlaceDto place = object == null ? null : names.place(object);
          if (place != null) {
            path.add(place);
          }
        });
    return List.copyOf(path);
  }

  @NotNull
  private static ExchangeTradeLegSectionDto section(@NotNull TradeRouteLegSection section) {
    return new ExchangeTradeLegSectionDto(
        section.kind(),
        Math.round(section.metres()),
        section.tunnel() == null ? null : tunnel(section.tunnel()));
  }

  @NotNull
  private static ExchangeTradeTunnelDto tunnel(@NotNull TradeRouteTunnel tunnel) {
    return new ExchangeTradeTunnelDto(
        ExchangeNames.cut(tunnel.fromSystemName()), ExchangeNames.cut(tunnel.toSystemName()));
  }

  @NotNull
  private static ExchangeTradeDetourDto detour(@NotNull TradeRouteDetour detour) {
    return new ExchangeTradeDetourDto(
        detour.closed().stream()
            .map(closed -> new ExchangeTradeClosureDto(tunnel(closed.tunnel()), closed.reason()))
            .toList(),
        secondsOrNull(detour.extraSeconds()),
        Math.round(detour.extraMetres()));
  }

  @NotNull
  private static ExchangeTradeLotDto lot(@NotNull TradeRouteLot lot) {
    return new ExchangeTradeLotDto(
        lot.commodityId(),
        lot.buyStop(),
        lot.sellStop(),
        lot.scuPerShip(),
        auec(lot.purchasePrice()),
        auec(lot.salePrice()));
  }

  @NotNull
  private static ExchangeTradeMarkDto mark(@NotNull RouteMark mark) {
    return new ExchangeTradeMarkDto(
        mark.terminalId(), mark.commodityId(), mark.side(), mark.remainingScu());
  }

  @NotNull
  ExchangeTradeChangeDto change(@NotNull TradeRouteChange change) {
    return new ExchangeTradeChangeDto(
        change.keptPlan(), figures(change.before()), lines(change.lines()));
  }

  /**
   * Maps the figures of a route.
   *
   * @param figures the figures
   * @return the figures for a client
   */
  @NotNull
  static ExchangeTradeFiguresDto figures(@NotNull TradeRouteFigures figures) {
    return new ExchangeTradeFiguresDto(
        auec(figures.profit()),
        secondsOrNull(figures.seconds()),
        auecOrNull(figures.profitPerHour()),
        figures.profitPerShip().stream().map(TradeRouteMapper::auec).toList(),
        figures.cautiousProfitPerShip().stream().map(TradeRouteMapper::auec).toList(),
        cautious(figures.cautious()));
  }

  /**
   * Maps what some cargo earns with the safety margin.
   *
   * @param earnings the earnings
   * @return the earnings for a client
   */
  @NotNull
  static ExchangeTradeCautiousDto cautious(@NotNull CautiousEarnings earnings) {
    return new ExchangeTradeCautiousDto(
        auec(earnings.profit()), auec(earnings.revenue()), auecOrNull(earnings.profitPerHour()));
  }

  /**
   * Maps buy-sell paths before and after an edit.
   *
   * @param lines the paths
   * @return the paths for a client
   */
  @NotNull
  @Unmodifiable
  List<ExchangeTradeChangeLineDto> lines(@NotNull List<TradeRouteChangeLine> lines) {
    return lines.stream()
        .map(line ->
            new ExchangeTradeChangeLineDto(
                line.status(),
                names.commodity(line.commodityId(), line.commodityName()),
                names.terminal(line.buyTerminalId(), line.buyTerminalName()),
                names.terminal(line.sellTerminalId(), line.sellTerminalName()),
                line.scuBefore(),
                line.scuAfter(),
                line.scuPerShipBefore(),
                line.scuPerShipAfter()))
        .toList();
  }

  /**
   * Maps a rating without the object it rates.
   *
   * @param rating the rating, or {@code null}
   * @return the rating for a client, or {@code null}
   */
  @Nullable
  static ExchangeTradeRatingDto ratingOrNull(@Nullable RatingAggregate rating) {
    return rating == null ? null : rating(rating);
  }

  /**
   * Maps a rating without the object it rates.
   *
   * @param rating the rating
   * @return the rating for a client
   */
  @NotNull
  static ExchangeTradeRatingDto rating(@NotNull RatingAggregate rating) {
    List<RatingShare> distribution = rating.distribution();
    return new ExchangeTradeRatingDto(
        rating.value(),
        rating.members(),
        rating.ageDays(),
        distribution == null
            ? null
            : distribution.stream()
                .map(share ->
                    new ExchangeTradeRatingDto.ExchangeTradeRatingShareDto(
                        share.value(), share.percent()))
                .toList());
  }

  @NotNull
  @Unmodifiable
  private static List<String> codes(@NotNull Collection<? extends Enum<?>> values) {
    return values.stream().map(Enum::name).sorted().toList();
  }

  @NotNull
  @Unmodifiable
  private static List<UUID> sorted(@NotNull Set<UUID> ids) {
    return ids.stream().sorted().toList();
  }

  @Nullable
  private static String nameOrNull(@Nullable String name) {
    return name == null ? null : ExchangeNames.cut(name);
  }

  /**
   * Rounds money to whole aUEC.
   *
   * @param amount the amount
   * @return the whole amount
   */
  static long auec(@NotNull BigDecimal amount) {
    return amount.setScale(0, RoundingMode.HALF_UP).longValueExact();
  }

  /**
   * Rounds money to whole aUEC.
   *
   * @param amount the amount, or {@code null}
   * @return the whole amount, or {@code null}
   */
  @Nullable
  static Long auecOrNull(@Nullable BigDecimal amount) {
    return amount == null ? null : auec(amount);
  }

  private static long seconds(double seconds) {
    return Math.round(seconds);
  }

  /**
   * Rounds a time to whole seconds.
   *
   * @param seconds the time, or {@code null}
   * @return the whole seconds, or {@code null}
   */
  @Nullable
  static Long secondsOrNull(@Nullable Double seconds) {
    return seconds == null ? null : seconds(seconds);
  }
}
