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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoHold;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlanner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.StopOffers;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;

/**
 * Tells whether a stop order can still reach a value, without planning its cargo (ADR-0472). Serves
 * one thread.
 *
 * <p>Two limits of the plan are replaced by prices, which only makes the best plan better: time
 * costs what a second is worth at the value, and an aUEC spent at a stop costs a premium that grows
 * towards the start, against which the whole capital earns the premium of the first stop. What is
 * left is a hold without a budget. Any premiums give a valid answer; they are moved towards the
 * stops where the plan overspends until the order drops out or the tries are used up.
 */
final class ValueCeiling {

  /** How far the premiums tried after none go towards the growth cash can reach at best. */
  private static final double[] FIRST_PREMIUMS = {0.25, 0.6};

  /** How often the premiums are improved. */
  private static final int IMPROVEMENTS = 20;

  private final RouteMarket market;
  private final RouteClock clock;
  private final RouteGoal goal;
  private final CargoHold pool;
  private final CashGrowth growth;
  private final Set<Integer> required;
  private final CargoPlanner planner = new CargoPlanner();

  /**
   * Prepares the ceiling of a search.
   *
   * @param market the terminals
   * @param clock the times
   * @param goal what counts
   * @param pool the hold and the cash of all ships together
   * @param growth how far cash can multiply
   * @param required the stops a route keeps even if it trades nothing there
   */
  ValueCeiling(
      @NotNull RouteMarket market,
      @NotNull RouteClock clock,
      @NotNull RouteGoal goal,
      @NotNull CargoHold pool,
      @NotNull CashGrowth growth,
      @NotNull Set<Integer> required) {
    this.market = market;
    this.clock = clock;
    this.goal = goal;
    this.pool = pool;
    this.growth = growth;
    this.required = required;
  }

  /**
   * Whether a route along the stops that trades at each of them may have a value.
   *
   * @param order the stops, at least two, every leg of which can be flown
   * @param value the value
   * @return {@code false} only when no such route has it
   */
  boolean allows(@NotNull StopOrder order, double value) {
    if (value == RouteGoal.NO_ANSWER) {
      return true;
    }
    double leastSeconds = clock.travelSeconds(order) + jobSeconds(order);
    if (leastSeconds > goal.longestSeconds(value)) {
      return false;
    }
    double[] surcharges = clock.surchargeShares(order);
    double needed = goal.leastSurplus(value, leastSeconds - Arrays.stream(surcharges).sum());
    return new Relaxation(order, goal.pricePerSecond(value), surcharges, needed).mayReach();
  }

  /** Adds up the shortest job at every stop that has one. */
  private double jobSeconds(@NotNull StopOrder order) {
    boolean roundTrip = clock.landings(order) > order.size();
    double seconds = 0;
    for (int position = 0; position < order.size(); position++) {
      if (!required.contains(order.at(position))) {
        int stop = order.at(position);
        boolean loads = roundTrip || position < order.size() - 1;
        boolean unloads = roundTrip || position > 0;
        seconds +=
            Math.min(
                loads ? clock.floor(stop, true).job() : Double.POSITIVE_INFINITY,
                unloads ? clock.floor(stop, false).job() : Double.POSITIVE_INFINITY);
      }
    }
    return seconds;
  }

  /** The hold of one order with prices for time and cash. */
  private final class Relaxation {

    private final int[] stops;

    /** What buying and selling an SCU costs at each stop for its time. */
    private final double[] perPurchase;

    private final double[] perSale;
    private final double needed;
    private final List<StopOffers> offers;

    /**
     * Prices the time of an order.
     *
     * @param order the stops
     * @param price what a second costs
     * @param surcharges what every ship that trades at a landing adds
     * @param needed the surplus the hold has to reach
     */
    private Relaxation(
        @NotNull StopOrder order, double price, double @NotNull [] surcharges, double needed) {
      this.stops =
          IntStream.range(0, clock.landings(order))
              .map(landing -> clock.stopAt(order, landing))
              .toArray();
      this.needed = needed;
      this.perPurchase = new double[stops.length];
      this.perSale = new double[stops.length];
      for (int landing = 0; price > 0 && landing < stops.length; landing++) {
        double perShip = surcharges[landing] / mostPerShip(landing);
        int stop = stops[landing];
        perPurchase[landing] = price * (clock.floor(stop, true).perScu() + perShip);
        perSale[landing] = price * (clock.floor(stop, false).perScu() + perShip);
      }
      this.offers =
          Arrays.stream(stops).mapToObj(stop -> market.stops().get(stop).offers()).toList();
    }

    /** Returns the most SCU one ship moves at a landing: its hold once at the ends, else twice. */
    private int mostPerShip(int landing) {
      return clock.largestHold() * (landing == 0 || landing == stops.length - 1 ? 1 : 2);
    }

    private boolean mayReach() {
      Long capital = pool.capital();
      double[] best = new double[stops.length];
      double least = surplus(best);
      if (capital == null || least < needed) {
        return least >= needed;
      }
      double[] reach = growth.fromEachStop(stops);
      for (double share : FIRST_PREMIUMS) {
        double[] premiums = Arrays.stream(reach).map(most -> share * (most - 1)).toArray();
        double surplus = surplus(premiums) + premiums[0] * capital;
        if (surplus < least) {
          least = surplus;
          best = premiums;
        }
        if (least < needed) {
          return false;
        }
      }
      return survives(best, capital);
    }

    /** Improves the premiums step by step; each step aims at the needed surplus. */
    private boolean survives(double @NotNull [] first, long capital) {
      double[] premiums = first;
      double[] spent = new double[stops.length];
      double surplus = surplus(premiums) + premiums[0] * capital;
      for (int step = 0; step < IMPROVEMENTS && surplus >= needed; step++) {
        planner.addUpSpending(offers, spent);
        double[] steps = stepsOf(premiums);
        double length = 0;
        for (int stop = 0; stop < steps.length; stop++) {
          double unspent = capital - spent[stop];
          spent[stop] = steps[stop] <= 0 && unspent > 0 ? 0 : unspent;
          length += spent[stop] * spent[stop];
        }
        if (length == 0) {
          return true;
        }
        double stride = (surplus - needed) / length;
        double[] next = new double[premiums.length];
        for (int stop = steps.length - 1; stop >= 0; stop--) {
          next[stop] = next[stop + 1] + Math.max(0, steps[stop] - stride * spent[stop]);
        }
        premiums = next;
        surplus = surplus(premiums) + premiums[0] * capital;
      }
      return surplus >= needed;
    }

    /** Returns by how much the premium of each stop but the last exceeds that of the next. */
    private static double @NotNull [] stepsOf(double @NotNull [] premiums) {
      return IntStream.range(0, premiums.length - 1)
          .mapToDouble(stop -> premiums[stop] - premiums[stop + 1])
          .toArray();
    }

    /** Returns what the hold earns at most after time and the premium of each stop. */
    private double surplus(double @NotNull [] premiums) {
      List<StopOffers> weighted = new ArrayList<>(stops.length);
      for (int stop = 0; stop < stops.length; stop++) {
        weighted.add(
            premiums[stop] == 0 && perPurchase[stop] == 0 && perSale[stop] == 0
                ? offers.get(stop)
                : offers.get(stop).weighted(1 + premiums[stop], perPurchase[stop], perSale[stop]));
      }
      return planner.profitWithoutBudget(weighted, pool.scu());
    }
  }
}
