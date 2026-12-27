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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.StopOverheads;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoLot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlan;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingFloor;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.ShipLoading;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The time of a route (REQ-TRADE-009, REQ-TRADE-014, REQ-TRADE-038). It asks for each leg once and
 * serves one thread.
 *
 * <p>A round trip's return belongs to the first stop: it takes its unloading, but no overhead of
 * its own, since the overhead covers arrival and departure together.
 */
final class RouteClock {

  /** Marks a leg nobody asked for yet; no leg takes a negative time. */
  private static final double UNASKED = -1;

  private static final int[] NOTHING = {};

  private final RouteMarket market;
  private final List<StopCandidate> stops;
  private final List<RouteShip> ships;
  private final StopOverheads overheads;
  private final boolean roundTrip;
  private final LoadingTimes loading;
  private final LegTimes legTimes;
  private final double[] legs;
  private final ShipLoading[] desks;

  /** The bounds of loading and unloading by stop. */
  private final LoadingFloor[] floors;

  /**
   * Prepares the clock of a search.
   *
   * @param query the request
   * @param market the terminals
   * @param loading the loading times
   * @param legTimes the flight times
   */
  RouteClock(
      @NotNull RouteQuery query,
      @NotNull RouteMarket market,
      @NotNull LoadingTimes loading,
      @NotNull LegTimes legTimes) {
    this.market = market;
    this.stops = market.stops();
    this.ships = query.ships();
    this.overheads = query.overheads();
    this.roundTrip = query.roundTrip();
    this.loading = loading;
    this.legTimes = legTimes;
    this.legs = new double[stops.size() * stops.size()];
    Arrays.fill(legs, UNASKED);
    this.desks = new ShipLoading[stops.size() * ships.size()];
    this.floors = new LoadingFloor[2 * stops.size()];
  }

  /** Returns how many times the route lands, its return included. */
  int landings(@NotNull StopOrder order) {
    return order.size() + (roundTrip ? 1 : 0);
  }

  /** Returns the stop at a landing; the last one of a round trip is the first stop again. */
  int stopAt(@NotNull StopOrder order, int landing) {
    return order.at(landing % order.size());
  }

  /** Whether a ship trades at the stop of a position, a round trip's return to it included. */
  boolean tradesAt(@NotNull EvaluatedRoute route, int position) {
    int size = route.order().size();
    return route.plans().stream()
        .flatMap(plan -> plan.lots().stream())
        .anyMatch(lot -> lot.buyStop() == position || lot.sellStop() % size == position);
  }

  /**
   * Adds up the flights and the stop overheads, all of the duration that no cargo changes.
   *
   * @param order the stops
   * @return the seconds, {@link LegTimes#UNKNOWN} or {@link LegTimes#UNREACHABLE}
   */
  double travelSeconds(@NotNull StopOrder order) {
    double seconds = 0;
    boolean unknown = false;
    for (int landing = 0; landing < landings(order); landing++) {
      if (landing > 0) {
        double leg = legSeconds(order, landing);
        if (leg == LegTimes.UNREACHABLE) {
          return LegTimes.UNREACHABLE;
        }
        unknown |= Double.isNaN(leg);
        seconds += leg;
      }
      seconds += overheadSeconds(order, landing);
    }
    return unknown ? LegTimes.UNKNOWN : seconds;
  }

  /** Returns the overhead of a landing, which a return and a stop at the place before have not. */
  double overheadSeconds(@NotNull StopOrder order, int landing) {
    return landing == order.size()
            || isAtPlaceOfPrevious(order, landing)
            || isAboard(order, landing)
        ? 0
        : overheads.overheadSeconds(terminalAt(order, landing).locationKind());
  }

  /** Returns the flight time to a landing after the first. */
  double legSeconds(@NotNull StopOrder order, int landing) {
    return leg(stopAt(order, landing - 1), stopAt(order, landing));
  }

  /** Whether a landing stands for the cargo aboard and takes no time. */
  boolean isAboard(@NotNull StopOrder order, int landing) {
    return market.isAboard(stopAt(order, landing));
  }

  private double leg(int from, int to) {
    int index = from * stops.size() + to;
    if (legs[index] == UNASKED) {
      legs[index] =
          market.isAboard(from)
              ? 0
              : legTimes.seconds(stops.get(from).terminal().id(), stops.get(to).terminal().id());
    }
    return legs[index];
  }

  /**
   * Computes how long a ship loads and unloads at a landing.
   *
   * @param order the stops
   * @param landing the landing
   * @param ship the ship's number
   * @param unloaded the SCU by commodity that leave it, or {@code null} without any
   * @param loaded the SCU by commodity that come aboard, or {@code null} without any
   * @return the seconds
   */
  double loadingSeconds(
      @NotNull StopOrder order,
      int landing,
      int ship,
      int @Nullable [] unloaded,
      int @Nullable [] loaded) {
    if (isAboard(order, landing)) {
      return 0;
    }
    ShipLoading desk = desk(stopAt(order, landing), ship);
    return (unloaded == null ? 0 : desk.unloadSeconds(unloaded))
        + (loaded == null ? 0 : desk.loadSeconds(loaded));
  }

  /**
   * Bounds from below how long any cargo keeps the convoy at a stop. The ships load side by side,
   * so at best each takes its equal part.
   *
   * @param stop the stop's number
   * @param loading whether to bound loading rather than unloading
   * @return the bound for the cargo of all ships together
   */
  @NotNull
  LoadingFloor floor(int stop, boolean loading) {
    int index = 2 * stop + (loading ? 0 : 1);
    if (floors[index] == null) {
      floors[index] = convoyFloor(stop, loading);
    }
    return floors[index];
  }

  @NotNull
  private LoadingFloor convoyFloor(int stop, boolean loading) {
    double job = Double.POSITIVE_INFINITY;
    double perScu = Double.POSITIVE_INFINITY;
    for (int ship = 0; ship < ships.size(); ship++) {
      LoadingFloor floor = desk(stop, ship).floor(loading);
      job = Math.min(job, floor.job());
      perScu = Math.min(perScu, floor.perScu());
    }
    return new LoadingFloor(job, perScu / ships.size());
  }

  /**
   * Returns what every ship beyond the first adds at a landing at least. Landings at one place in a
   * row share it, so a route takes at least the sum over its landings of each share times the ships
   * beyond the first.
   *
   * @param order the stops
   * @return the seconds by landing, zeros for a single ship
   */
  double @NotNull [] surchargeShares(@NotNull StopOrder order) {
    double[] shares = new double[landings(order)];
    int next;
    for (int first = 0; ships.size() > 1 && first < shares.length; first = next) {
      next = first + 1;
      while (next < shares.length && isAtPlaceOfPrevious(order, next)) {
        next++;
      }
      Arrays.fill(shares, first, next, surchargePerShip(order, first) / (next - first));
    }
    return shares;
  }

  /** Returns what a ship beyond the first that loads or unloads at a landing adds. */
  double surchargePerShip(@NotNull StopOrder order, int landing) {
    return isAboard(order, landing)
        ? 0
        : overheads.convoySurchargeSeconds(terminalAt(order, landing).locationKind());
  }

  /** Returns the SCU of the largest hold. */
  int largestHold() {
    return ships.stream().mapToInt(RouteShip::plannedScu).max().orElseThrow();
  }

  /** Whether two ships take the same boxes, so that the same cargo takes them the same time. */
  boolean loadAlike(int one, int another) {
    return ships.get(one).containerSizes().equals(ships.get(another).containerSizes());
  }

  /** Lists the box sizes some ship uses at two landings, the largest first. */
  @NotNull
  @Unmodifiable
  List<Integer> boxSizes(@NotNull StopOrder order, int landing, int other) {
    return IntStream.range(0, ships.size())
        .boxed()
        .flatMap(ship ->
            Stream.of(landing, other)
                .filter(at -> !isAboard(order, at))
                .flatMap(at -> desk(stopAt(order, at), ship).boxSizes().stream()))
        .distinct()
        .sorted(Comparator.reverseOrder())
        .toList();
  }

  /**
   * Returns what the ships beyond the first that load or unload at a landing add. Landings at one
   * place in a row add it once, for the landing with the most ships.
   *
   * @param order the stops
   * @param landing the landing
   * @param ships how many ships the convoy has
   * @param shipsAt how many of them load or unload at a landing
   * @return the seconds
   */
  double surchargeSeconds(
      @NotNull StopOrder order, int landing, int ships, @NotNull IntUnaryOperator shipsAt) {
    if (ships == 1) {
      return 0;
    }
    int charged = 1;
    for (int before = landing; isAtPlaceOfPrevious(order, before); before--) {
      charged = Math.max(charged, shipsAt.applyAsInt(before - 1));
    }
    return (double) Math.max(0, shipsAt.applyAsInt(landing) - charged)
        * surchargePerShip(order, landing);
  }

  /** Adds up the surcharges of a route. */
  double surchargeSeconds(@NotNull StopOrder order, int ships, @NotNull IntUnaryOperator shipsAt) {
    double seconds = 0;
    for (int landing = 0; ships > 1 && landing < landings(order); landing++) {
      seconds += surchargeSeconds(order, landing, ships, shipsAt);
    }
    return seconds;
  }

  /** Returns how many ships load or unload at a landing. */
  static int shipsHandled(int landing, @NotNull List<CargoPlan> plans) {
    return (int)
        plans.stream()
            .filter(plan ->
                plan.lots().stream()
                    .anyMatch(lot -> lot.buyStop() == landing || lot.sellStop() == landing))
            .count();
  }

  /** Describes what each ship does at a landing. */
  @NotNull
  List<ShipHandling> handling(
      @NotNull StopOrder order, int landing, @NotNull List<CargoPlan> plans) {
    return IntStream.range(0, plans.size())
        .mapToObj(ship -> {
          int[] unloaded = amounts(plans.get(ship), landing, CargoLot::sellStop);
          int[] loaded = amounts(plans.get(ship), landing, CargoLot::buyStop);
          if (unloaded.length + loaded.length == 0 || isAboard(order, landing)) {
            return new ShipHandling(null, null);
          }
          ShipLoading desk = desk(stopAt(order, landing), ship);
          return new ShipHandling(
              unloaded.length == 0 ? null : desk.unload(unloaded),
              loaded.length == 0 ? null : desk.load(loaded));
        })
        .toList();
  }

  @NotNull
  private ShipLoading desk(int stop, int ship) {
    int index = stop * ships.size() + ship;
    if (desks[index] == null) {
      desks[index] = loading.at(stops.get(stop).terminal(), ships.get(ship));
    }
    return desks[index];
  }

  /** Adds up what a ship moves at a landing per commodity. */
  private static int @NotNull [] amounts(
      @NotNull CargoPlan plan, int landing, @NotNull ToIntFunction<CargoLot> side) {
    int count = 0;
    int[] commodities = NOTHING;
    int[] amounts = NOTHING;
    for (CargoLot lot : plan.lots()) {
      if (side.applyAsInt(lot) != landing) {
        continue;
      }
      int index = 0;
      while (index < count && commodities[index] != lot.commodity()) {
        index++;
      }
      if (index == count) {
        count++;
        commodities = Arrays.copyOf(commodities, count);
        amounts = Arrays.copyOf(amounts, count);
        commodities[index] = lot.commodity();
      }
      amounts[index] += lot.scu();
    }
    return amounts;
  }

  /** Whether a landing follows one at the same place, which costs its loading alone. */
  private boolean isAtPlaceOfPrevious(@NotNull StopOrder order, int landing) {
    if (landing == 0) {
      return false;
    }
    RouteTerminal previous = terminalAt(order, landing - 1);
    RouteTerminal current = terminalAt(order, landing);
    return current.placeId() != null && Objects.equals(previous.placeId(), current.placeId());
  }

  @NotNull
  private RouteTerminal terminalAt(@NotNull StopOrder order, int landing) {
    return stops.get(stopAt(order, landing)).terminal();
  }
}
