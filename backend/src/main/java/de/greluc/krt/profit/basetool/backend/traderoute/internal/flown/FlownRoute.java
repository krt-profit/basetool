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

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLeg;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteShare;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.Underway;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Cuts the route of a flight into what is done and the rest the engine plans, and joins them again
 * (REQ-TRADE-066). The rest starts with the cargo aboard as landing zero; its landing one is the
 * stop the convoy is at or flies to.
 */
public final class FlownRoute {

  private final FlightState state;
  private final DoneCargo done;
  private final int openStop;

  /**
   * Reads a flight.
   *
   * @param state the flight, something of whose route is done
   */
  public FlownRoute(@NotNull FlightState state) {
    this.state = state;
    this.done = new DoneCargo(state);
    this.openStop = state.position().openStop();
  }

  /**
   * Returns what turns a landing of the rest into a stop of the route.
   *
   * @return the offset
   */
  public int offset() {
    return openStop - Underway.NEXT_LANDING;
  }

  /**
   * Says where the flight stands when its rest is planned.
   *
   * @return the cargo aboard at its average cost and the trades done at the stop
   */
  @NotNull
  public Underway underway() {
    List<ShipAccount> accounts = state.done().ships();
    Set<UUID> commodities =
        accounts.stream()
            .flatMap(account -> account.aboard().keySet().stream())
            .collect(Collectors.toSet());
    return new Underway(
        openStop == 0 ? null : state.route().stops().get(openStop - 1).placeId(),
        commodities.stream().sorted().map(commodity -> cargoOf(commodity, accounts)).toList(),
        state.jobs().stream()
            .filter(job -> job.isTicked() && job.key().stop() == openStop)
            .map(FlownTrade::key)
            .map(key -> new Underway.Closed(key.commodityId(), key.side(), key.ship()))
            .toList());
  }

  @NotNull
  private static Underway.Cargo cargoOf(
      @NotNull UUID commodity, @NotNull List<ShipAccount> accounts) {
    List<ShipAccount.Stock> stocks =
        accounts.stream()
            .map(account -> account.aboard().getOrDefault(commodity, ShipAccount.Stock.NONE))
            .toList();
    long cost = stocks.stream().mapToLong(ShipAccount.Stock::cost).sum();
    int scu = stocks.stream().mapToInt(ShipAccount.Stock::scu).sum();
    return new Underway.Cargo(
        commodity, stocks.stream().map(ShipAccount.Stock::scu).toList(), cost / scu);
  }

  /**
   * Adds up how long the done stops and the legs to the open one take by plan.
   *
   * @return the seconds, or {@code null} with a leg of unknown time
   */
  @Nullable
  public Double doneSeconds() {
    return seconds(
        state.route().stops().subList(0, openStop), state.route().legs().subList(0, openStop));
  }

  /**
   * Lists the cargo of a plan that can still be carried.
   *
   * @param plan the plan of the whole route
   * @return the trades, those of the cargo aboard bought at {@link Underway#ABOARD}
   */
  @NotNull
  @Unmodifiable
  public List<PlannedTrade> restOf(@NotNull List<PlannedTrade> plan) {
    return new RestCargo(state, done).of(plan);
  }

  /**
   * Joins what is done with a planned rest.
   *
   * @param rest the rest, from the cargo aboard on
   * @param roundTrip whether its last stop is the return to the route's first one
   * @return the whole route with the actual quantities and prices of what is done
   */
  @NotNull
  public TradeRoute joined(@NotNull TradeRoute rest, boolean roundTrip) {
    TradeRoute flown = state.route();
    List<TradeRouteStop> stops = joinedStops(rest, roundTrip);
    List<TradeRouteLeg> legs = new ArrayList<>(flown.legs().subList(0, openStop));
    legs.addAll(rest.legs().subList(Underway.NEXT_LANDING, rest.legs().size()));
    Double seconds = seconds(stops, legs);
    List<FlownTrade> jobs = jobsOf(stops);
    List<ShipAccount> accounts = accountsOf(jobs);
    List<ShipAccount> cautious = accountsOf(cautious(jobs, stops));
    long revenue = accounts.stream().mapToLong(FlownRoute::revenueOf).sum();
    long profit = accounts.stream().mapToLong(FlownRoute::profitOf).sum();
    return new TradeRoute(
        RouteDescriber.titleOf(stops),
        RouteDescriber.money(profit),
        seconds,
        RouteDescriber.perHour(profit, seconds),
        RouteDescriber.money(cautious.stream().mapToLong(ShipAccount::peakOutlay).sum()),
        RouteDescriber.money(revenue),
        RouteDescriber.cautious(
            cautious.stream().mapToLong(FlownRoute::profitOf).sum(),
            cautious.stream().mapToLong(FlownRoute::revenueOf).sum(),
            seconds),
        rest.runsCovered(),
        rest.oldestPriceAt() == null ? flown.oldestPriceAt() : rest.oldestPriceAt(),
        flown.estimated() || rest.estimated(),
        roundTrip,
        stops,
        legs,
        done.lotsWith(rest.lots(), offset()),
        IntStream.range(0, accounts.size())
            .mapToObj(ship ->
                shareOf(
                    state.ships().get(ship).shipTypeId(),
                    accounts.get(ship),
                    cautious.get(ship),
                    seconds))
            .toList(),
        rest.marks(),
        rest.removedTerminalIds(),
        rest.missingForcedTerminalIds(),
        rest.change());
  }

  /**
   * Lists the loading jobs of a joined route: the ticked ones of the flight and those its open
   * stops plan.
   *
   * @param stops the stops of the whole route
   * @return the jobs, without the unticked ones of the done stops
   */
  @NotNull
  @Unmodifiable
  public List<FlownTrade> jobsOf(@NotNull List<TradeRouteStop> stops) {
    return Stream.concat(
            state.jobs().stream().filter(FlownTrade::isTicked),
            plannedJobs(stops).stream()
                .filter(job -> job.key().stop() >= openStop && !done.isTicked(job.key())))
        .toList();
  }

  /**
   * Lists the loading jobs some stops plan.
   *
   * @param stops the stops of a whole route
   * @return one job per trade and ship that takes part in it
   */
  @NotNull
  @Unmodifiable
  public static List<FlownTrade> plannedJobs(@NotNull List<TradeRouteStop> stops) {
    return IntStream.range(0, stops.size())
        .boxed()
        .flatMap(stop ->
            stops.get(stop).trades().stream()
                .flatMap(trade ->
                    IntStream.range(0, trade.scuPerShip().size())
                        .filter(ship -> trade.scuPerShip().get(ship) > 0)
                        .mapToObj(ship ->
                            new FlownTrade(
                                new FlownTrade.Key(stop, ship, trade.commodityId(), trade.side()),
                                trade.scuPerShip().get(ship),
                                RouteDescriber.hundredths(trade.price()),
                                null))))
        .toList();
  }

  /**
   * Prices what is still to be traded with the safety margin; what is traded stays exact.
   *
   * @param jobs the loading jobs of a route
   * @param stops its stops
   * @return the jobs in the same order; one that no stop plans any more keeps its price
   */
  @NotNull
  @Unmodifiable
  static List<FlownTrade> cautious(
      @NotNull List<FlownTrade> jobs, @NotNull List<TradeRouteStop> stops) {
    return jobs.stream().map(job -> job.isTicked() ? job : cautious(job, stops)).toList();
  }

  @NotNull
  private static FlownTrade cautious(@NotNull FlownTrade job, @NotNull List<TradeRouteStop> stops) {
    FlownTrade.Key key = job.key();
    return stops.get(key.stop()).trades().stream()
        .filter(
            trade -> trade.side() == key.side() && trade.commodityId().equals(key.commodityId()))
        .findFirst()
        .map(trade -> job.withPlannedPrice(RouteDescriber.hundredths(trade.cautiousPrice())))
        .orElse(job);
  }

  @NotNull
  private List<ShipAccount> accountsOf(@NotNull List<FlownTrade> jobs) {
    return FlightLedger.ofAll(jobs, state.ships().size(), openStop).ships();
  }

  @NotNull
  private List<TradeRouteStop> joinedStops(@NotNull TradeRoute rest, boolean roundTrip) {
    List<TradeRouteStop> stops = new ArrayList<>();
    for (int stop = 0; stop < openStop; stop++) {
      stops.add(
          state
              .route()
              .stops()
              .get(stop)
              .withTrades(done.tradesAt(stop))
              .withLoadingAdvice(List.of()));
    }
    stops.addAll(rest.stops().subList(Underway.NEXT_LANDING, rest.stops().size()));
    if (state.jobs().stream().anyMatch(job -> job.isTicked() && job.key().stop() == openStop)) {
      stops.set(openStop, partlyDone(stops.get(openStop)));
    }
    if (roundTrip) {
      stops.addLast(
          stops.removeLast().withOverheadSeconds(0).withViolations(stops.getFirst().violations()));
    }
    return stops;
  }

  /** Adds what was traded at the stop, which keeps the time it takes as a whole. */
  @NotNull
  private TradeRouteStop partlyDone(@NotNull TradeRouteStop planned) {
    TradeRouteStop before = state.route().stops().get(openStop);
    return planned
        .withTrades(done.tradesAt(openStop, planned.trades()))
        .withSurchargeSeconds(Math.max(before.surchargeSeconds(), planned.surchargeSeconds()))
        .withLoadingSeconds(Math.max(before.loadingSeconds(), planned.loadingSeconds()));
  }

  /**
   * Finds the terminals no stop of the rest may be any more.
   *
   * @param roundTrip whether the route returns to its first stop
   * @return the terminals of the done stops, without the one it returns to
   */
  @NotNull
  @Unmodifiable
  public Set<UUID> doneTerminals(boolean roundTrip) {
    Set<UUID> terminals =
        state.route().stops().subList(0, openStop).stream()
            .map(TradeRouteStop::terminalId)
            .collect(Collectors.toCollection(HashSet::new));
    if (roundTrip) {
      terminals.remove(state.route().stops().getFirst().terminalId());
    }
    return Set.copyOf(terminals);
  }

  @Nullable
  private static Double seconds(
      @NotNull Collection<TradeRouteStop> stops, @NotNull Collection<TradeRouteLeg> legs) {
    if (legs.stream().map(TradeRouteLeg::seconds).anyMatch(Objects::isNull)) {
      return null;
    }
    return legs.stream().map(TradeRouteLeg::seconds).mapToDouble(Double::doubleValue).sum()
        + stops.stream()
            .mapToDouble(
                stop -> stop.overheadSeconds() + stop.surchargeSeconds() + stop.loadingSeconds())
            .sum();
  }

  private static long revenueOf(@NotNull ShipAccount account) {
    return account.earned().revenue() + account.planned().revenue();
  }

  private static long profitOf(@NotNull ShipAccount account) {
    return account.earned().profit() + account.planned().profit();
  }

  @NotNull
  private static TradeRouteShare shareOf(
      @NotNull UUID shipType,
      @NotNull ShipAccount account,
      @NotNull ShipAccount cautious,
      @Nullable Double seconds) {
    long profit = profitOf(account);
    return new TradeRouteShare(
        shipType,
        RouteDescriber.money(cautious.peakOutlay()),
        RouteDescriber.money(revenueOf(account)),
        RouteDescriber.money(profit),
        RouteDescriber.perHour(profit, seconds),
        RouteDescriber.cautious(profitOf(cautious), revenueOf(cautious), seconds));
  }
}
