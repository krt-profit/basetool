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
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.ShipLoading;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.ToIntFunction;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;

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

  private final List<StopCandidate> stops;
  private final List<RouteShip> ships;
  private final StopOverheads overheads;
  private final boolean roundTrip;
  private final LoadingTimes loading;
  private final LegTimes legTimes;
  private final double[] legs;
  private final ShipLoading[] desks;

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
    this.stops = market.stops();
    this.ships = query.ships();
    this.overheads = query.overheads();
    this.roundTrip = query.roundTrip();
    this.loading = loading;
    this.legTimes = legTimes;
    this.legs = new double[stops.size() * stops.size()];
    Arrays.fill(legs, UNASKED);
    this.desks = new ShipLoading[stops.size() * ships.size()];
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
    return landing == order.size() || isAtPlaceOfPrevious(order, landing)
        ? 0
        : overheads.overheadSeconds(terminalAt(order, landing).locationKind());
  }

  /** Returns the flight time to a landing after the first. */
  double legSeconds(@NotNull StopOrder order, int landing) {
    return leg(stopAt(order, landing - 1), stopAt(order, landing));
  }

  private double leg(int from, int to) {
    int index = from * stops.size() + to;
    if (legs[index] == UNASKED) {
      legs[index] =
          legTimes.seconds(stops.get(from).terminal().id(), stops.get(to).terminal().id());
    }
    return legs[index];
  }

  /**
   * Computes how long the cargo keeps the ships at a landing: the longest loading of one ship.
   *
   * @param order the stops
   * @param landing the landing
   * @param plans the cargo of each ship, in the order of the ships
   * @return the seconds, without the surcharge of a convoy
   */
  double handlingSeconds(@NotNull StopOrder order, int landing, @NotNull List<CargoPlan> plans) {
    double longest = 0;
    for (int ship = 0; ship < plans.size(); ship++) {
      int[] unloaded = amounts(plans.get(ship), landing, CargoLot::sellStop);
      int[] loaded = amounts(plans.get(ship), landing, CargoLot::buyStop);
      if (unloaded.length + loaded.length == 0) {
        continue;
      }
      ShipLoading desk = desk(stopAt(order, landing), ship);
      double seconds =
          (unloaded.length == 0 ? 0 : desk.unloadSeconds(unloaded))
              + (loaded.length == 0 ? 0 : desk.loadSeconds(loaded));
      longest = Math.max(longest, seconds);
    }
    return longest;
  }

  /**
   * Returns what the ships beyond the first that load or unload at a landing add. Landings at one
   * place in a row add it once, for the landing with the most ships.
   */
  double surchargeSeconds(@NotNull StopOrder order, int landing, @NotNull List<CargoPlan> plans) {
    if (plans.size() == 1) {
      return 0;
    }
    long charged = 1;
    for (int before = landing; isAtPlaceOfPrevious(order, before); before--) {
      charged = Math.max(charged, shipsHandled(before - 1, plans));
    }
    return (double) Math.max(0, shipsHandled(landing, plans) - charged)
        * overheads.convoySurchargeSeconds(terminalAt(order, landing).locationKind());
  }

  /** Adds up the surcharges of a route. */
  double surchargeSeconds(@NotNull StopOrder order, @NotNull List<CargoPlan> plans) {
    return plans.size() == 1
        ? 0
        : IntStream.range(0, landings(order))
            .mapToDouble(landing -> surchargeSeconds(order, landing, plans))
            .sum();
  }

  private static long shipsHandled(int landing, @NotNull List<CargoPlan> plans) {
    return plans.stream()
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
          if (unloaded.length + loaded.length == 0) {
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
