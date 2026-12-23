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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import java.time.Duration;
import org.jetbrains.annotations.NotNull;

/**
 * What a search looks for (REQ-TRADE-021). Values are ordered so that a higher one is better.
 *
 * @param objective what to optimise
 * @param limitSeconds the longest duration, infinite without a limit
 * @param minimumProfit the least profit in hundredths of an aUEC, zero without a minimum
 */
record RouteGoal(@NotNull RouteObjective objective, double limitSeconds, long minimumProfit) {

  /** The value of a route that is no answer, whatever it is compared with. */
  static final double NO_ANSWER = Double.NEGATIVE_INFINITY;

  /** Hundredths in an aUEC. */
  static final long HUNDREDTHS = 100;

  private static final double SECONDS_PER_HOUR = 3600;

  /** The share of an amount that rounding may cost. */
  private static final double ROUNDING = 1e-9;

  /**
   * Reads the goal of a request.
   *
   * @param query the request
   * @return the goal
   */
  @NotNull
  static RouteGoal of(@NotNull RouteQuery query) {
    Duration limit = query.timeLimit();
    Long minimum = query.minimumProfit();
    return new RouteGoal(
        query.objective(),
        limit == null ? Double.POSITIVE_INFINITY : limit.toSeconds(),
        minimum == null ? 0 : minimum * HUNDREDTHS);
  }

  /** Returns the same goal without a limit, for a route that breaks it all the same. */
  @NotNull
  RouteGoal withoutLimits() {
    return new RouteGoal(objective, Double.POSITIVE_INFINITY, minimumProfit);
  }

  /** Whether a route without a known duration is no answer (REQ-TRADE-016). */
  boolean needsTime() {
    return objective != RouteObjective.MAX_PROFIT || limitSeconds < Double.POSITIVE_INFINITY;
  }

  /** Whether a duration breaks the time limit; an unknown one may. */
  boolean isExceededBy(double seconds) {
    return limitSeconds < Double.POSITIVE_INFINITY && !(seconds <= limitSeconds);
  }

  /**
   * Rates a route a member may choose although it meets no goal: by its profit, or by its profit
   * per hour as soon as time counts.
   *
   * @param profit the profit in hundredths of an aUEC
   * @param seconds the duration
   * @return the rate, {@link #NO_ANSWER} when it needs a time nobody knows
   */
  double rate(long profit, double seconds) {
    if (objective == RouteObjective.MAX_PROFIT) {
      return profit;
    }
    return Double.isNaN(seconds) ? NO_ANSWER : profit * SECONDS_PER_HOUR / seconds;
  }

  /** Whether leaving cargo behind can make a route better (REQ-TRADE-034). */
  boolean trims() {
    return needsTime() && objective != RouteObjective.FASTEST;
  }

  /**
   * Rates a route. While a route misses a limit its value still tells how far it is from it, so
   * that a search can climb towards one that meets it.
   *
   * @param profit the profit in hundredths of an aUEC
   * @param seconds the duration
   * @return the value, {@link #NO_ANSWER} for a route that must not be flown
   */
  double value(long profit, double seconds) {
    if (profit <= 0
        || seconds == LegTimes.UNREACHABLE
        || (needsTime() && !(seconds <= limitSeconds))) {
      return NO_ANSWER;
    }
    return switch (objective) {
      case MAX_PROFIT -> profit;
      case PROFIT_PER_HOUR -> profit * SECONDS_PER_HOUR / seconds;
      case FASTEST -> -seconds * Math.max(1, (double) minimumProfit / profit);
    };
  }

  /**
   * Returns what a second costs at a value: a route reaches the value only when its profit pays for
   * its duration at this price.
   *
   * @param value the value to reach, above {@link #NO_ANSWER}
   * @return hundredths of an aUEC per second
   */
  double pricePerSecond(double value) {
    return switch (objective) {
      case MAX_PROFIT -> 0;
      case PROFIT_PER_HOUR -> Math.max(0, value) / SECONDS_PER_HOUR;
      case FASTEST -> minimumProfit / -value;
    };
  }

  /**
   * Returns what cargo has to earn at least to reach a value, less what its own time costs.
   *
   * @param value the value to reach, above {@link #NO_ANSWER}
   * @param seconds the time no cargo changes
   * @return hundredths of an aUEC, a little less than exact so that rounding excludes no route
   */
  double leastSurplus(double value, double seconds) {
    double price = pricePerSecond(value);
    double surplus =
        (objective == RouteObjective.MAX_PROFIT ? value : 0) + (price == 0 ? 0 : price * seconds);
    return surplus - Math.abs(surplus) * ROUNDING - 1;
  }

  /** Returns the longest duration at which a route can still have a value. */
  double longestSeconds(double value) {
    return objective == RouteObjective.FASTEST ? -value : limitSeconds;
  }

  /** Returns the largest difference between two values the member may see as equal. */
  double tolerance() {
    return switch (objective) {
      case MAX_PROFIT, PROFIT_PER_HOUR -> HUNDREDTHS;
      case FASTEST -> 1;
    };
  }

  /**
   * Whether a route meets every limit.
   *
   * @param profit the profit in hundredths of an aUEC
   * @param seconds the duration
   * @return {@code true} when it can be shown
   */
  boolean isMetBy(long profit, double seconds) {
    return value(profit, seconds) != NO_ANSWER && profit >= minimumProfit;
  }

  /**
   * Rounds the value of a route to what the member sees: whole aUEC, aUEC per hour or seconds.
   *
   * @param profit the profit in hundredths of an aUEC
   * @param seconds the duration
   * @return the rounded value
   */
  long shown(long profit, double seconds) {
    return switch (objective) {
      case MAX_PROFIT -> profit / HUNDREDTHS;
      case PROFIT_PER_HOUR -> Math.round(profit * SECONDS_PER_HOUR / seconds / HUNDREDTHS);
      case FASTEST -> -Math.round(seconds);
    };
  }
}
