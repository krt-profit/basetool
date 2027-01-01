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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

/** The bounds every route request is validated against. */
public final class RouteRequestLimits {

  /** The most ships of a request, counts included (REQ-TRADE-017). */
  public static final int MAX_SHIPS = 10;

  /** The largest hold an entry can state, beyond every ship of the game. */
  public static final int MAX_HOLD_SCU = 200_000;

  /** The largest box a commodity is traded in. */
  public static final int LARGEST_CONTAINER_SCU = 32;

  /** How many box sizes there are. */
  public static final int MAX_CONTAINER_SIZES = 7;

  /** The fewest stops a request may ask for (REQ-TRADE-020). */
  public static final int MIN_STOPS = 2;

  /** The most stops of a short search; one over more waits for the long slot (REQ-TRADE-042). */
  public static final int SHORT_SEARCH_STOPS = 5;

  /** The most stops a request may ask for and a limit of the settings may allow. */
  public static final int MAX_STOPS = 100;

  /** The longest time limit of a request in minutes. */
  public static final int MAX_TIME_LIMIT_MINUTES = 100_000;

  /** The most runs a route can be planned for (REQ-TRADE-036). */
  public static final int MAX_RUNS = 100;

  /** The number of distinct commodities aboard each ship in a fresh request. */
  public static final int DEFAULT_MAX_DISTINCT_COMMODITIES = 3;

  /** The safety margin in percent of a request that names none (REQ-TRADE-200). */
  public static final int DEFAULT_SAFETY_MARGIN_PERCENT = 5;

  /** The highest safety margin in percent (REQ-TRADE-200). */
  public static final int MAX_SAFETY_MARGIN_PERCENT = 25;

  /** The highest amount of a request in whole aUEC. */
  public static final long MAX_AUEC = 1_000_000_000_000L;

  /** The lowest limit on a mean danger or bug rating (REQ-TRADE-128). */
  public static final String LOWEST_MEAN = "1";

  /** The highest limit on a mean danger or bug rating (REQ-TRADE-128). */
  public static final String HIGHEST_MEAN = "4.5";

  /** The step of a limit on a mean danger or bug rating (REQ-TRADE-128). */
  public static final String MEAN_STEP = "0.5";

  /** The lowest limit on the availability in percent (REQ-TRADE-128). */
  public static final int LOWEST_PERCENT = 10;

  /** The highest limit on the availability in percent (REQ-TRADE-128). */
  public static final int HIGHEST_PERCENT = 90;

  /** The step of a limit on the availability in percent (REQ-TRADE-128). */
  public static final int PERCENT_STEP = 10;

  /** Non-instantiable constant holder. */
  private RouteRequestLimits() {}
}
