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
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQueries;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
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
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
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

  private static final PriceRules PRICE_RULES = new PriceRules(new TradePriceLimits(7, 15), 3, 5);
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

  private void legIs(TravelLeg leg) {
    when(geometry.leg(any(TravelPlace.class), any(TravelPlace.class), any())).thenReturn(leg);
  }

  @Test
  void aForecastBuyerSurvivesFiveMoreProfitableUnconfirmedBuyers() {
    legIs(new TravelLeg.Unknown(FROM, TO, TravelGap.NO_TUNNEL));
    ResolvedRequest market = marketWithBuyers(5);
    List<ComputedRoute> published = new ArrayList<>();

    RouteComputationResult result = computation.search(market, published::add, () -> false);

    assertThat(result.complete()).isTrue();
    assertThat(result.routes()).hasSize(5);
    assertThat(result.routes().getFirst().plan().profit()).isEqualTo(20_500);
    assertThat(published).containsExactly(result.routes().getFirst());
    assertThat(result.routes().getLast().plan().stops().getLast().terminalId()).isEqualTo(CITY);
    assertThat(result.routes())
        .extracting(route -> route.plan().stops().getLast().terminalId())
        .doesNotHaveDuplicates();
  }

  @Test
  void aComparisonRespectsExcludedDestinationsAndTheSearchDeadline() {
    legIs(new TravelLeg.Unknown(FROM, TO, TravelGap.NO_TUNNEL));
    ResolvedRequest market = marketWithBuyers(5);
    ResolvedRequest excluded =
        market.withQuery(market.query().withExcludedTerminalIds(Set.of(CITY)));

    assertThat(computation.search(excluded, _ -> {}, () -> false).routes())
        .hasSize(5)
        .noneMatch(route -> route.plan().stops().getLast().terminalId().equals(CITY));
    assertThat(computation.search(market, _ -> {}, () -> true).complete()).isFalse();
  }

  @Test
  void anOrdinaryAlternativeWithDemandKeepsItsPlace() {
    legIs(new TravelLeg.Unknown(FROM, TO, TravelGap.NO_TUNNEL));
    assertThat(computation.search(marketWithBuyers(2), _ -> {}, () -> false).routes())
        .extracting(route -> route.plan().profit())
        .containsExactly(20_200L, 20_100L, 10_000L);
  }

  @Test
  void aComparisonSkipsTheWinnersTerminalsAndReplacesOnlyItsOwnSet() {
    legIs(new TravelLeg.Unknown(FROM, TO, TravelGap.NO_TUNNEL));
    UUID other = new UUID(3, 1);
    UUID gas = new UUID(3, 2);
    RouteSnapshot original = snapshot();
    var offers = new ArrayList<>(original.offers());
    offers.add(offer(other, TradeSide.SALE, 180));
    offers.add(
        new RouteOffer(
            MINE, gas, TradeSide.PURCHASE, 100, 500, TradePriceAge.FRESH, true, Instant.EPOCH));
    offers.add(
        new RouteOffer(
            CITY, gas, TradeSide.SALE, 500, null, TradePriceAge.FRESH, true, Instant.EPOCH));
    offers.add(
        new RouteOffer(
            other, gas, TradeSide.SALE, 300, null, TradePriceAge.FRESH, true, Instant.EPOCH));
    var commodities = new HashMap<>(original.commodities());
    commodities.put(gas, new RouteCommodity(gas, Set.of(), false, Set.of()));
    var terminals = new HashMap<>(original.terminals());
    terminals.put(other, terminal(other));
    ResolvedRequest market =
        request(
            new RouteSnapshot(
                original.starSystemIds(),
                terminals,
                original.categoryIds(),
                commodities,
                original.loading(),
                offers,
                original.ratings()));

    RouteComputationResult result = computation.search(market, _ -> {}, () -> false);

    assertThat(result.routes())
        .extracting(route -> route.plan().stops().getLast().terminalId())
        .containsExactly(CITY, other);
    assertThat(result.routes())
        .extracting(route -> route.plan().profit())
        .containsExactly(40_000L, 8_000L);
  }

  private ResolvedRequest marketWithBuyers(int count) {
    RouteSnapshot original = snapshot();
    var terminals = new HashMap<>(original.terminals());
    var rows = new ArrayList<>(original.offers());
    for (int i = 1; i <= count; i++) {
      UUID buyer = new UUID(2, i);
      terminals.put(buyer, terminal(buyer));
      rows.add(offer(buyer, TradeSide.SALE, 300 + i).withScu(null));
    }
    return request(
        new RouteSnapshot(
            original.starSystemIds(),
            terminals,
            original.categoryIds(),
            original.commodities(),
            original.loading(),
            rows,
            original.ratings()));
  }

  private RouteComputationResult compute() {
    return computation.search(request(snapshot()), _ -> {}, () -> false);
  }

  private ResolvedRequest request(RouteSnapshot market) {
    return new ResolvedRequest(
        mock(RouteRequest.class),
        RouteQueries.with(RouteObjective.MAX_PROFIT).withMaxStops(2),
        Set.of(),
        new RouteData(NO_CATALOGUE, geometry, PRICE_RULES, RouteRatings.NONE, "v1", Instant.EPOCH),
        market,
        TravelConditions.WITHOUT_SHIP,
        List.of(),
        0);
  }

  private static RouteSnapshot snapshot() {
    return new RouteSnapshot(
        Set.of(),
        Map.of(MINE, terminal(MINE), CITY, terminal(CITY)),
        Set.of(),
        Map.of(ORE, new RouteCommodity(ORE, Set.of(), false, Set.of())),
        RouteQueries.LOADING,
        List.of(offer(MINE, TradeSide.PURCHASE, 100), offer(CITY, TradeSide.SALE, 200)),
        RouteRatings.NONE);
  }

  private static RouteTerminal terminal(UUID id) {
    return new RouteTerminal(
        id, null, null, LocationKind.CITY, Set.of(LoadingMode.LOADING_DOCK), 32, false, null, null);
  }

  private static RouteOffer offer(UUID terminal, TradeSide side, long price) {
    return new RouteOffer(
        terminal, ORE, side, price, 500, TradePriceAge.FRESH, true, Instant.EPOCH);
  }

  private static JumpConnection tunnel() {
    return new JumpConnection(
        new JumpGateway(new UUID(4, 1), "Nyx Gateway", new UUID(5, 1), "Stanton"),
        new JumpGateway(new UUID(4, 2), "Stanton Gateway", new UUID(5, 2), "Nyx"));
  }
}
