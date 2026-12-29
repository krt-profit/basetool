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
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoLot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlan;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Describes the routes of a search in full.
 *
 * @param market the terminals
 * @param clock the times
 */
record RoutePlans(@NotNull RouteMarket market, @NotNull RouteClock clock) {

  @NotNull
  RoutePlan describe(@NotNull EvaluatedRoute route) {
    int landings = clock.landings(route.order());
    List<PlannedStop> stops =
        IntStream.range(0, landings).mapToObj(landing -> stop(route, landing)).toList();
    return new RoutePlan(
        stops,
        IntStream.range(1, landings)
            .mapToObj(landing -> clock.legSeconds(route.order(), landing))
            .toList(),
        lots(route),
        route.plans().stream().map(plan -> result(route.order(), plan)).toList(),
        runsCovered(stops),
        oldestPrice(route));
  }

  /** Returns what a route's ships earn together at the expected prices. */
  long expectedProfit(@NotNull EvaluatedRoute route) {
    return route.plans().stream()
        .mapToLong(plan -> result(route.order(), plan).expected().profit())
        .sum();
  }

  /** Returns some cargo at the expected prices; what is aboard keeps what it cost. */
  @NotNull
  CargoLot expected(@NotNull StopOrder order, @NotNull CargoLot lot) {
    return new CargoLot(
        lot.commodity(),
        lot.buyStop(),
        lot.sellStop(),
        lot.scu(),
        clock.isAboard(order, lot.buyStop())
            ? lot.purchasePrice()
            : offersAt(order, lot.buyStop()).purchaseOf(lot.commodity()).price(),
        offersAt(order, lot.sellStop()).saleOf(lot.commodity()).price());
  }

  @NotNull
  private ShipResult result(@NotNull StopOrder order, @NotNull CargoPlan plan) {
    return new ShipResult(
        plan.peakOutlay(),
        ShipResult.Earnings.of(plan.lots()),
        ShipResult.Earnings.of(plan.lots().stream().map(lot -> expected(order, lot)).toList()));
  }

  @NotNull
  private List<RouteLot> lots(@NotNull EvaluatedRoute route) {
    Map<Path, List<CargoLot>> byPath = new TreeMap<>();
    route.plans().stream()
        .flatMap(plan -> plan.lots().stream())
        .forEach(lot -> byPath.computeIfAbsent(Path.of(lot), _ -> new ArrayList<>()).add(lot));
    return byPath.entrySet().stream()
        .map(entry -> {
          Path path = entry.getKey();
          CargoLot any = expected(route.order(), entry.getValue().getFirst());
          return new RouteLot(
              market.commodities().get(path.commodity()).id(),
              path.buyStop(),
              path.sellStop(),
              scuPerShip(route, lot -> Path.of(lot).equals(path)),
              any.purchasePrice(),
              any.salePrice());
        })
        .toList();
  }

  @NotNull
  private static List<Integer> scuPerShip(
      @NotNull EvaluatedRoute route, @NotNull Predicate<CargoLot> counted) {
    return route.plans().stream()
        .map(plan -> plan.lots().stream().filter(counted).mapToInt(CargoLot::scu).sum())
        .toList();
  }

  @NotNull
  private PlannedStop stop(@NotNull EvaluatedRoute route, int landing) {
    StopCandidate candidate = market.stops().get(clock.stopAt(route.order(), landing));
    List<TradeLine> trades = new ArrayList<>();
    for (int commodity : traded(route, landing, CargoLot::sellStop)) {
      trades.add(line(route, landing, commodity, CargoLot::sellStop, candidate.saleOf(commodity)));
    }
    if (!clock.isAboard(route.order(), landing)) {
      for (int commodity : traded(route, landing, CargoLot::buyStop)) {
        trades.add(
            line(route, landing, commodity, CargoLot::buyStop, candidate.purchaseOf(commodity)));
      }
    }
    return new PlannedStop(
        candidate.terminal().id(),
        trades,
        clock.handling(route.order(), landing, route.plans()),
        clock.overheadSeconds(route.order(), landing),
        clock.surchargeSeconds(
            route.order(),
            landing,
            route.plans().size(),
            at -> RouteClock.shipsHandled(at, route.plans())));
  }

  @NotNull
  private static TreeSet<Integer> traded(
      @NotNull EvaluatedRoute route, int landing, @NotNull ToIntFunction<CargoLot> side) {
    TreeSet<Integer> commodities = new TreeSet<>();
    route.plans().stream()
        .flatMap(plan -> plan.lots().stream())
        .filter(lot -> side.applyAsInt(lot) == landing)
        .forEach(lot -> commodities.add(lot.commodity()));
    return commodities;
  }

  @NotNull
  private static TradeLine line(
      @NotNull EvaluatedRoute route,
      int landing,
      int commodity,
      @NotNull ToIntFunction<CargoLot> side,
      @NotNull RouteOffer offer) {
    List<Integer> scuPerShip =
        scuPerShip(route, lot -> side.applyAsInt(lot) == landing && lot.commodity() == commodity);
    return new TradeLine(offer, scuPerShip.stream().mapToInt(Integer::intValue).sum(), scuPerShip);
  }

  /** Finds the trade that runs out first; one without a stated amount never does. */
  @NotNull
  private static OptionalInt runsCovered(@NotNull List<PlannedStop> stops) {
    return stops.stream()
        .flatMap(stop -> stop.trades().stream())
        .filter(line -> line.offer().scu() != null)
        .mapToInt(line -> line.offer().scu() / line.scu())
        .min();
  }

  /** Finds when the oldest price a route uses was reported, {@code null} without cargo. */
  @Nullable
  Instant oldestPrice(@NotNull EvaluatedRoute route) {
    return route.plans().stream()
        .flatMap(plan -> plan.lots().stream())
        .flatMap(lot ->
            Stream.concat(
                clock.isAboard(route.order(), lot.buyStop())
                    ? Stream.empty()
                    : Stream.of(offersAt(route.order(), lot.buyStop()).purchaseOf(lot.commodity())),
                Stream.of(offersAt(route.order(), lot.sellStop()).saleOf(lot.commodity()))))
        .map(RouteOffer::reportedAt)
        .min(Comparator.naturalOrder())
        .orElse(null);
  }

  @NotNull
  private StopCandidate offersAt(@NotNull StopOrder order, int landing) {
    return market.stops().get(clock.stopAt(order, landing));
  }

  /** Where cargo is bought and sold, ordered as the route flies. */
  private record Path(int buyStop, int sellStop, int commodity) implements Comparable<Path> {

    private static final Comparator<Path> ORDER =
        Comparator.comparingInt(Path::buyStop)
            .thenComparingInt(Path::sellStop)
            .thenComparingInt(Path::commodity);

    @NotNull
    private static Path of(@NotNull CargoLot lot) {
      return new Path(lot.buyStop(), lot.sellStop(), lot.commodity());
    }

    @Override
    public int compareTo(@NotNull Path other) {
      return ORDER.compare(this, other);
    }
  }
}
