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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Cargo left behind for its loading time (REQ-TRADE-034), worked out by hand: a freight elevator
 * takes 20 s per box, a leg ten minutes, a stop five.
 */
class LeftBehindCargoTest {

  private static final int ORE = 100;
  private static final int GAS = 101;
  private static final LoadingMode ELEVATOR = LoadingMode.FREIGHT_ELEVATOR;

  /** Leaves 1,500 s for boxes, which are 37 at 40 s each. */
  private static final Duration LIMIT = Duration.ofMinutes(45);

  @Test
  void aTimeLimitLeavesTheBoxesThatStillFit() {
    RoutePlan plan = best(within(LIMIT, 2, ship(100)), elevators(1));

    assertThat(plan.profit()).isEqualTo(37 * 100 * 100);
    assertThat(plan.seconds()).hasValue(2 * 300 + 600 + 37 * 40);
  }

  @Test
  void aCargoThatFitsTheLimitStaysWhole() {
    assertThat(best(within(LIMIT, 2, ship(30)), elevators(1)).profit()).isEqualTo(30 * 100 * 100);
  }

  @Test
  void everyShipOfAConvoyKeepsTheBoxesThatStillFit() {
    RoutePlan plan = best(within(LIMIT, 2, ship(100), ship(60)), elevators(1));

    assertThat(plan.profit()).isEqualTo(2 * 34 * 100 * 100);
    assertThat(plan.seconds()).hasValue(2 * 300 + 600 + 34 * 40 + 2 * 60);
  }

  @Test
  void largeBoxesStayAboardBeforeSmallOnes() {
    RoutePlan plan = best(within(Duration.ofSeconds(1_200 + 3 * 40), 2, ship(39)), elevators(32));

    assertThat(plan.profit()).isEqualTo(38 * 100 * 100);
  }

  @Test
  void theLeastProfitableTradeMakesRoomForTheLimit() {
    HandMadeMarket market = elevators(1).sells(1, GAS, 100, 20).buys(2, GAS, 1_000, 20);

    RoutePlan plan = best(within(LIMIT, 2, ship(100)), market);

    assertThat(plan.profit()).isEqualTo((20 * 900 + 17 * 100) * 100);
  }

  @Test
  void perHourABoxTooSmallForItsTimeStaysBehind() {
    RouteQuery query =
        RouteInstances.query(List.of(ship(39)), 2, false, RouteObjective.PROFIT_PER_HOUR);

    assertThat(best(query, elevators(32)).profit()).isEqualTo(38 * 100 * 100);
  }

  @Test
  void aLimitNoCargoFitsGivesNoRoute() {
    assertThat(routes(within(Duration.ofMinutes(20), 2, ship(100)), elevators(1))).isEmpty();
  }

  /** Two terminals with elevators and more ore than any hold. */
  private static HandMadeMarket elevators(int largestBox) {
    return new HandMadeMarket()
        .terminal(1, 11, ELEVATOR, largestBox)
        .terminal(2, 12, ELEVATOR, largestBox)
        .sells(1, ORE, 100, 1_000)
        .buys(2, ORE, 200, 1_000);
  }

  private static RouteQuery within(Duration limit, int maxStops, RouteShip... ships) {
    return RouteInstances.within(
        RouteInstances.query(List.of(ships), maxStops, false, RouteObjective.MAX_PROFIT), limit);
  }

  private static RoutePlan best(RouteQuery query, HandMadeMarket market) {
    return routes(query, market).getFirst();
  }

  private static List<RoutePlan> routes(RouteQuery query, HandMadeMarket market) {
    return new RouteSearch(
            query,
            market.snapshot(),
            HandMadeMarket.legs(),
            new SearchEffort(5, 5, 8, 2, 8),
            () -> false)
        .run(_ -> {})
        .routes();
  }

  private static RouteShip ship(int hold) {
    return RouteInstances.ship(hold, null);
  }
}
