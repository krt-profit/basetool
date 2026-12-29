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
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Reports how long searches take (REQ-TRADE-045), on the market of a folder with stored UEX answers
 * or, without one, on a seeded market of the same size. It judges nothing.
 */
final class RouteSearchMeasurement {

  private static final int TERMINALS = 160;
  private static final int COMMODITIES = 90;
  private static final int HOLD = 696;
  private static final long CAPITAL = 5_000_000;
  private static final int CONVOY = 10;
  private static final int SHORTEST = 2;
  private static final int LONGEST = 10;
  private static final double NANOS_PER_MILLI = 1e6;

  private final RouteInstances.Market market;

  private RouteSearchMeasurement(RouteInstances.Market market) {
    this.market = market;
  }

  /**
   * Prints one line per search.
   *
   * @param args the folder of the stored answers or nothing, and the safety margin in percent
   */
  public static void main(String[] args) {
    boolean live = args.length > 0 && !args[0].isBlank();
    int margin = args.length > 1 ? Integer.parseInt(args[1]) : 0;
    RouteInstances.Market market =
        (live
                ? new UexMarketFiles(Path.of(args[0])).read()
                : RouteInstances.market(1, TERMINALS, COMMODITIES))
            .withSafetyMargin(margin);
    System.out.printf(
        Locale.ROOT,
        "%s market with a margin of %d %%: %d terminals, %d commodities, %d offers; flight times"
            + " are seeded%n",
        live ? "stored" : "seeded",
        margin,
        market.snapshot().terminals().size(),
        market.snapshot().commodities().size(),
        market.snapshot().offers().size());
    new RouteSearchMeasurement(market).report();
  }

  private void report() {
    for (int ships : new int[] {1, CONVOY}) {
      for (boolean limited : new boolean[] {false, true}) {
        for (RouteObjective objective : RouteObjective.values()) {
          for (int stops = SHORTEST; stops <= LONGEST; stops++) {
            search(ships, limited, objective, stops);
          }
        }
      }
    }
  }

  private void search(int ships, boolean limited, RouteObjective objective, int stops) {
    RouteShip ship = RouteInstances.ship(HOLD, limited ? CAPITAL : null);
    RouteQuery query =
        RouteInstances.query(Collections.nCopies(ships, ship), stops, false, objective);
    long start = System.nanoTime();
    List<EvaluatedRoute> routes =
        new RouteSearch(query, market.snapshot(), market.legs(), SearchEffort.THOROUGH, () -> false)
            .answers((_, _) -> {});
    double millis = (System.nanoTime() - start) / NANOS_PER_MILLI;
    System.out.printf(
        Locale.ROOT,
        "%2d ship(s), %s cash, %-15s up to %2d stops: %8.0f ms, %s%n",
        ships,
        limited ? "limited" : "ample  ",
        objective,
        stops,
        millis,
        routes.isEmpty() ? "no route" : "%.0f".formatted(routes.getFirst().value()));
  }
}
