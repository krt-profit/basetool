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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpGateway;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.AvoidedConnection;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteAvoidances;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.PriceAge;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.PriceRules;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQueries;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.TradeSide;
import de.greluc.krt.profit.basetool.backend.travel.api.ClosedTunnel;
import de.greluc.krt.profit.basetool.backend.travel.api.ClosureReason;
import de.greluc.krt.profit.basetool.backend.travel.api.Detour;
import de.greluc.krt.profit.basetool.backend.travel.api.PathPoint;
import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGap;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelPlace;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A search on the travel model's legs (REQ-TRADE-016, REQ-TRADE-030, REQ-TRADE-187). */
class RouteComputationTest {

  private static final UUID MINE = new UUID(0, 1);
  private static final UUID CITY = new UUID(0, 2);
  private static final UUID ORE = new UUID(0, 9);
  private static final PathPoint FROM = new PathPoint.MapObject(new UUID(1, 1));
  private static final PathPoint WAYPOINT = new PathPoint.MapObject(new UUID(1, 2));
  private static final PathPoint TO = new PathPoint.UnlinkedTerminal(CITY);

  private static final PriceRules PRICE_RULES =
      new PriceRules(Duration.ofDays(7), Duration.ofDays(15), 3, 5);
  private static final RouteCatalogue NO_CATALOGUE =
      new RouteCatalogue(Set.of(), Map.of(), Set.of(), Map.of(), RouteQueries.LOADING, List.of());

  private final TravelGeometry geometry = mock(TravelGeometry.class);
  private final RouteComputation computation =
      new RouteComputation(BoundProperties.defaults(TradeRouteProperties.class));

  @Test
  void everyLegCarriesThePathItsDurationWasComputedOn() {
    TravelLeg leg =
        new TravelLeg.Known(
            List.of(FROM, WAYPOINT, TO),
            List.of(new PathSection.Jump(4_000), new PathSection.Jump(6_000)),
            8_000.0,
            700.0,
            Set.of(TravelEstimate.ORBIT_DISTANCE),
            null);
    legIs(leg);

    ComputedRoute route = compute().routes().getFirst();

    assertThat(route.legs()).containsExactly(leg);
    assertThat(route.plan().legSeconds()).containsExactly(700.0);
    assertThat(route.isEstimated()).isTrue();
  }

  @Test
  void theDetoursOfARouteAreCountedAndTheirTimeIsAddedUp() {
    Detour detour =
        new Detour(
            List.of(new ClosedTunnel(tunnel(), ClosureReason.AVOIDED_CONNECTION)), 90.0, 500.0);
    legIs(
        new TravelLeg.Known(
            List.of(FROM, TO),
            List.of(new PathSection.Jump(4_000)),
            4_000.0,
            700.0,
            Set.of(),
            detour));

    ComputedRoute route = compute().routes().getFirst();

    assertThat(route.detours()).containsExactly(detour);
    assertThat(route.detourSeconds()).isEqualTo(90);
    assertThat(route.isEstimated()).isFalse();
  }

  @Test
  void anUnknownLegLeavesTheDurationOpenAndAnUnreachableOneIsNotFlown() {
    legIs(new TravelLeg.Unknown(FROM, TO, TravelGap.NO_TUNNEL));
    assertThat(compute().routes().getFirst().plan().seconds()).isEmpty();

    legIs(new TravelLeg.Unreachable(FROM, TO, Set.of(ClosureReason.AVOIDED_SYSTEM)));
    assertThat(compute().routes()).isEmpty();
  }

  @Test
  void anAvoidanceTheGraphNoLongerHoldsIsNamed() {
    legIs(new TravelLeg.Unknown(FROM, TO, TravelGap.NO_TUNNEL));
    RouteAvoidances gone =
        new RouteAvoidances(
            Set.of(new AvoidedConnection(new UUID(3, 1), new UUID(3, 2))), Set.of());

    RouteComputationResult result = computation.search(request(gone), _ -> {}, () -> false);

    assertThat(result.vanished()).isEqualTo(gone);
    assertThat(result.dataVersion()).isEqualTo("v1");
  }

  private void legIs(TravelLeg leg) {
    when(geometry.leg(any(TravelPlace.class), any(TravelPlace.class), any())).thenReturn(leg);
  }

  private RouteComputationResult compute() {
    return computation.search(request(RouteAvoidances.DEFAULT), _ -> {}, () -> false);
  }

  private ResolvedRequest request(RouteAvoidances vanished) {
    return new ResolvedRequest(
        RouteQueries.with(RouteObjective.MAX_PROFIT),
        new RouteData(NO_CATALOGUE, geometry, PRICE_RULES, "v1"),
        snapshot(),
        TravelConditions.WITHOUT_SHIP,
        vanished);
  }

  private static RouteSnapshot snapshot() {
    return new RouteSnapshot(
        Set.of(),
        Map.of(MINE, terminal(MINE), CITY, terminal(CITY)),
        Set.of(),
        Map.of(ORE, new RouteCommodity(ORE, Set.of(), false, Set.of())),
        RouteQueries.LOADING,
        List.of(offer(MINE, TradeSide.PURCHASE, 100), offer(CITY, TradeSide.SALE, 200)));
  }

  private static RouteTerminal terminal(UUID id) {
    return new RouteTerminal(
        id, null, null, LocationKind.CITY, Set.of(LoadingMode.LOADING_DOCK), 32, false, null, null);
  }

  private static RouteOffer offer(UUID terminal, TradeSide side, long price) {
    return new RouteOffer(terminal, ORE, side, price, 500, PriceAge.FRESH, true, Instant.EPOCH);
  }

  private static JumpConnection tunnel() {
    return new JumpConnection(
        new JumpGateway(new UUID(4, 1), "Nyx Gateway", new UUID(5, 1), "Stanton"),
        new JumpGateway(new UUID(4, 2), "Stanton Gateway", new UUID(5, 2), "Nyx"));
  }
}
