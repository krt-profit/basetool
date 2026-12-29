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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDetour;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDeviations;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDifference;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLeg;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLot;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteShipDeviation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStopDeviation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTradeDeviation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Compares a stored route with what it is on today's data (REQ-TRADE-085). */
@Component
@RequiredArgsConstructor
public class RouteDeviations {

  private final TradeRouteProperties properties;

  /**
   * Compares a stored route with its stops and cargo planned anew.
   *
   * @param before the stored route
   * @param now the route on the same stops today
   * @param market what the terminals offer today
   * @param ships what became of the ships
   * @return the deviations
   */
  @NotNull
  public TradeRouteDeviations between(
      @NotNull RouteBaseline before,
      @NotNull TradeRoute now,
      @NotNull MarketToday market,
      @NotNull ShipsToday ships) {
    return new TradeRouteDeviations(
        true,
        TradeRouteDifference.of(before.route().profit(), now.profit()),
        TradeRouteDifference.of(seconds(before.route().seconds()), seconds(now.seconds())),
        TradeRouteDifference.of(before.route().profitPerHour(), now.profitPerHour()),
        stops(before.route(), market, Set.of()),
        ships(before.ships(), ships),
        changedDetours(before.route().legs(), now.legs()));
  }

  /**
   * Says why a stored route can no longer be computed.
   *
   * @param before the stored route
   * @param market what the terminals offer today
   * @param ships what became of the ships
   * @param unreachable the names of the star systems out of reach
   * @return the deviations, without any figure of today
   */
  @NotNull
  public TradeRouteDeviations notComputable(
      @NotNull RouteBaseline before,
      @NotNull MarketToday market,
      @NotNull ShipsToday ships,
      @NotNull Set<String> unreachable) {
    TradeRoute route = before.route();
    return new TradeRouteDeviations(
        false,
        TradeRouteDifference.of(route.profit(), null),
        TradeRouteDifference.of(seconds(route.seconds()), null),
        TradeRouteDifference.of(route.profitPerHour(), null),
        stops(route, market, unreachable),
        ships(before.ships(), ships),
        List.of());
  }

  /**
   * Finds the price of a stored route that moved most, expected or last reported.
   *
   * @param route the stored route
   * @param market what the terminals offer today
   * @return the change in percent, or {@code null} when none reaches the share that counts as a
   *     deviation
   */
  @Nullable
  public BigDecimal largestPriceChange(@NotNull TradeRoute route, @NotNull MarketToday market) {
    return route.stops().stream()
        .flatMap(stop ->
            stop.trades().stream()
                .flatMap(trade -> {
                  RouteOffer offer = market.find(stop.terminalId(), trade);
                  return Stream.of(expectedPrice(trade, offer), lastPrice(trade, offer));
                }))
        .filter(price -> price.isAtLeast(properties.deviation().priceChangePercent()))
        .map(TradeRouteDifference::percent)
        .filter(Objects::nonNull)
        .max(Comparator.comparing(BigDecimal::abs))
        .orElse(null);
  }

  @NotNull
  private static TradeRouteDifference expectedPrice(
      @NotNull TradeRouteTrade planned, @Nullable RouteOffer offer) {
    return TradeRouteDifference.of(
        planned.price(), offer == null ? null : RouteDescriber.money(offer.price()));
  }

  @NotNull
  private static TradeRouteDifference lastPrice(
      @NotNull TradeRouteTrade planned, @Nullable RouteOffer offer) {
    return TradeRouteDifference.of(
        planned.lastPrice(), offer == null ? null : RouteDescriber.money(offer.lastPrice()));
  }

  @Nullable
  private static BigDecimal seconds(@Nullable Double seconds) {
    return seconds == null ? null : BigDecimal.valueOf(seconds);
  }

  @NotNull
  private List<TradeRouteStopDeviation> stops(
      @NotNull TradeRoute route, @NotNull MarketToday market, @NotNull Set<String> unreachable) {
    return IntStream.range(0, route.stops().size())
        .mapToObj(stop -> stop(route, stop, market, unreachable))
        .filter(stop -> stop.obstacle() != null || !stop.trades().isEmpty())
        .toList();
  }

  @NotNull
  private TradeRouteStopDeviation stop(
      @NotNull TradeRoute route,
      int position,
      @NotNull MarketToday market,
      @NotNull Set<String> unreachable) {
    TradeRouteStop stop = route.stops().get(position);
    if (!market.hasTerminal(stop.terminalId())) {
      return new TradeRouteStopDeviation(
          position, TradeRouteStopDeviation.Obstacle.TERMINAL_GONE, List.of());
    }
    boolean outOfReach =
        stop.starSystemName() != null && unreachable.contains(stop.starSystemName());
    return new TradeRouteStopDeviation(
        position,
        outOfReach ? TradeRouteStopDeviation.Obstacle.UNREACHABLE : null,
        stop.trades().stream()
            .map(trade -> trade(route, position, trade, market))
            .filter(RouteDeviations::isWorthNaming)
            .toList());
  }

  private static boolean isWorthNaming(@NotNull TradeRouteTradeDeviation trade) {
    return !trade.kinds().isEmpty() || isChanged(trade.price()) || isChanged(trade.lastPrice());
  }

  private static boolean isChanged(@NotNull TradeRouteDifference price) {
    return price.difference() != null && price.difference().signum() != 0;
  }

  @NotNull
  private TradeRouteTradeDeviation trade(
      @NotNull TradeRoute route,
      int stop,
      @NotNull TradeRouteTrade planned,
      @NotNull MarketToday market) {
    UUID terminal = route.stops().get(stop).terminalId();
    RouteOffer offer = market.find(terminal, planned);
    Set<TradeRouteTradeDeviation.Kind> kinds = kindsOf(planned, offer, market);
    if (planned.side() == TradeSide.PURCHASE
        && route.lots().stream()
            .filter(lot -> lot.buyStop() == stop && lot.commodityId().equals(planned.commodityId()))
            .anyMatch(lot -> !isSellable(route, lot, market))) {
      kinds.add(TradeRouteTradeDeviation.Kind.NOT_SELLABLE);
    }
    TradeRouteDifference expected = expectedPrice(planned, offer);
    TradeRouteDifference last = lastPrice(planned, offer);
    int threshold = properties.deviation().priceChangePercent();
    return new TradeRouteTradeDeviation(
        planned.commodityId(),
        planned.commodityName(),
        planned.side(),
        kinds,
        planned.scu(),
        offer == null ? Integer.valueOf(0) : market.scuPerRun(offer),
        expected,
        last,
        expected.isAtLeast(threshold) || last.isAtLeast(threshold));
  }

  @NotNull
  private static Set<TradeRouteTradeDeviation.Kind> kindsOf(
      @NotNull TradeRouteTrade planned, @Nullable RouteOffer offer, @NotNull MarketToday market) {
    Set<TradeRouteTradeDeviation.Kind> kinds = EnumSet.noneOf(TradeRouteTradeDeviation.Kind.class);
    if (offer == null) {
      kinds.add(
          switch (planned.side()) {
            case PURCHASE -> TradeRouteTradeDeviation.Kind.SOLD_OUT;
            case SALE -> TradeRouteTradeDeviation.Kind.NO_DEMAND;
          });
      return kinds;
    }
    if (!market.admits(offer)) {
      kinds.add(TradeRouteTradeDeviation.Kind.FILTERED_OUT);
    }
    Integer available = market.scuPerRun(offer);
    if (available != null && available < planned.scu()) {
      kinds.add(TradeRouteTradeDeviation.Kind.AMOUNT_SHORT);
    }
    switch (offer.age()) {
      case FRESH -> {}
      case STALE -> kinds.add(TradeRouteTradeDeviation.Kind.PRICE_STALE);
      case EXPIRED -> kinds.add(TradeRouteTradeDeviation.Kind.PRICE_EXPIRED);
      case null -> throw new IllegalStateException("An offer has an age");
    }
    return kinds;
  }

  private static boolean isSellable(
      @NotNull TradeRoute route, @NotNull TradeRouteLot lot, @NotNull MarketToday market) {
    RouteOffer sale =
        market.find(
            route.stops().get(lot.sellStop()).terminalId(), lot.commodityId(), TradeSide.SALE);
    return sale != null && sale.age() != TradePriceAge.EXPIRED && market.admits(sale);
  }

  @NotNull
  private static List<TradeRouteShipDeviation> ships(
      @NotNull List<RouteJobShip> before, @NotNull ShipsToday today) {
    return IntStream.range(0, before.size())
        .mapToObj(ship -> ship(ship, before.get(ship), today))
        .filter(ship -> !ship.kinds().isEmpty())
        .toList();
  }

  @NotNull
  private static TradeRouteShipDeviation ship(
      int position, @NotNull RouteJobShip before, @NotNull ShipsToday today) {
    RouteJobShip now = position < today.ships().size() ? today.ships().get(position) : null;
    Set<TradeRouteShipDeviation.Kind> kinds = EnumSet.noneOf(TradeRouteShipDeviation.Kind.class);
    if (today.gone().contains(position)) {
      kinds.add(TradeRouteShipDeviation.Kind.HANGAR_SHIP_GONE);
    }
    if (today.withoutCargo().contains(position)) {
      kinds.add(TradeRouteShipDeviation.Kind.NO_CARGO_SPACE);
    } else if (today.refused().contains(position)) {
      kinds.add(TradeRouteShipDeviation.Kind.NOT_USABLE);
    }
    if (now != null) {
      kinds.addAll(ofLoadout(before, now));
    }
    return new TradeRouteShipDeviation(
        position,
        kinds,
        before.plannedScu(),
        now == null ? null : Integer.valueOf(now.plannedScu()),
        before.driveItemId(),
        now == null ? null : now.driveItemId());
  }

  /** A catalogue type has no loadout, so its change is none of a loadout. */
  @NotNull
  private static Set<TradeRouteShipDeviation.Kind> ofLoadout(
      @NotNull RouteJobShip before, @NotNull RouteJobShip now) {
    Set<TradeRouteShipDeviation.Kind> kinds = EnumSet.noneOf(TradeRouteShipDeviation.Kind.class);
    RouteJobLoadout loadout = now.loadout();
    if (loadout == null) {
      return kinds;
    }
    if (loadout.chosenGone()) {
      kinds.add(TradeRouteShipDeviation.Kind.CHOSEN_LOADOUT_GONE);
    }
    if (isLoadoutChanged(before, now)) {
      kinds.add(TradeRouteShipDeviation.Kind.LOADOUT_CHANGED);
    }
    return kinds;
  }

  private static boolean isLoadoutChanged(@NotNull RouteJobShip before, @NotNull RouteJobShip now) {
    RouteShipDrive flown = before.values().drive();
    RouteShipDrive flies = now.values().drive();
    return !Objects.equals(before.driveItemId(), now.driveItemId())
        || !before.values().withDrive(flies).performsLike(now.values())
        || (flown != null && flies != null && isCraftedOtherwise(flown, flies));
  }

  /** Other values are another make of the drive only while the same game version states both. */
  private static boolean isCraftedOtherwise(
      @NotNull RouteShipDrive flown, @NotNull RouteShipDrive flies) {
    return flown.crafted() != flies.crafted()
        || (flown.gameVersion() != null
            && flown.gameVersion().equals(flies.gameVersion())
            && !RouteShipDrive.flySame(flown, flies));
  }

  @NotNull
  private static List<Integer> changedDetours(
      @NotNull List<TradeRouteLeg> before, @NotNull List<TradeRouteLeg> now) {
    return IntStream.range(0, Math.min(before.size(), now.size()))
        .filter(leg -> !closuresOf(before.get(leg)).equals(closuresOf(now.get(leg))))
        .boxed()
        .toList();
  }

  @NotNull
  private static List<TradeRouteDetour.Closure> closuresOf(@NotNull TradeRouteLeg leg) {
    return Stream.ofNullable(leg.detour()).flatMap(detour -> detour.closed().stream()).toList();
  }
}
