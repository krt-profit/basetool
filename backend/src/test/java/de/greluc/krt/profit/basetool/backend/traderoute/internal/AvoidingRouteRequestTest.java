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

import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.connection;
import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.gate;
import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueReader;
import de.greluc.krt.profit.basetool.backend.traderoute.api.AvoidedConnection;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteAvoidances;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteRequestResolverTest.Draft;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.Avoidances;
import de.greluc.krt.profit.basetool.backend.travel.internal.geometry.StarmapGeometry;
import de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What a whole request that avoids something is planned with (REQ-TRADE-029). */
class AvoidingRouteRequestTest {

  private static final UUID MEMBER = UUID.randomUUID();
  private static final RouteAvoidances TO_NYX =
      new RouteAvoidances(
          Set.of(new AvoidedConnection(id(gate("nyx", "stanton")), id(gate("stanton", "nyx")))),
          Set.of());

  private static final RouteSnapshot SNAPSHOT =
      new RouteSnapshot(
          Set.of(id("stanton"), id("nyx")),
          Stream.of(
                  terminal("home", "stanton"),
                  terminal("gateway", "stanton"),
                  terminal("far", "nyx"))
              .collect(Collectors.toMap(RouteTerminal::id, Function.identity())),
          Set.of(),
          Map.of());

  private static final StarmapGeometry GEOMETRY =
      StarmapGeometry.of(
          new TravelFactsBuilder()
              .tunnel("stanton", "nyx")
              .terminal("home", "home orbit")
              .terminal("gateway", gate("stanton", "nyx"))
              .in("nyx")
              .terminal("far", "far orbit")
              .build(),
          new TravelTimes(10, 300));

  private final RouteShipResolver ships = mock(RouteShipResolver.class);
  private final TradeCatalogueReader catalogue = mock(TradeCatalogueReader.class);
  private final RouteRequestResolver resolver =
      new RouteRequestResolver(
          () -> SNAPSHOT,
          ships,
          new RouteReferenceResolver(catalogue),
          new RouteReachability(catalogue),
          () -> GEOMETRY,
          new TradeRouteProperties(new TradeRouteProperties.Limits(10, 10)));

  @BeforeEach
  void setUp() {
    RouteShip ship = new RouteShip(id("type"), null, 100, 0, null, null, true);
    when(ships.resolve(any(), any()))
        .thenReturn(List.of(new FlyingShip(ship, TestDrives.TS_2, null)));
  }

  @Test
  @DisplayName("the legs are flown under the request's avoidances and its gateways are no stops")
  void theAvoidancesReachTheLegsAndTheStops() {
    ResolvedRequest open = resolver.resolve(new Draft().build(), MEMBER);
    ResolvedRequest avoiding = resolver.resolve(new Draft().avoided(TO_NYX).build(), MEMBER);

    assertThat(open.travel().avoided()).isEqualTo(Avoidances.NONE);
    assertThat(open.query().excludedTerminalIds()).isEmpty();
    assertThat(avoiding.travel().avoided())
        .isEqualTo(new Avoidances(Set.of(connection("stanton", "nyx")), Set.of()));
    assertThat(avoiding.query().excludedTerminalIds()).containsExactly(id("gateway"));
  }

  @Test
  @DisplayName(
      "a request whose terminals cannot reach each other is refused with the system's name")
  void anUnreachableEndIsRefused() {
    when(catalogue.starSystemNames(Set.of(id("nyx")))).thenReturn(Map.of(id("nyx"), "Nyx"));
    Draft journey = new Draft().start(id("home")).end(id("far"));

    assertThat(resolver.resolve(journey.build(), MEMBER).query().namedTerminalIds()).hasSize(2);
    assertThatThrownBy(() -> resolver.resolve(journey.avoided(TO_NYX).build(), MEMBER))
        .hasMessage("error.traderoute.terminals.systemUnreachable")
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            problem -> {
              assertThat(problem.getProblemCode())
                  .isEqualTo(TradeRouteProblemCode.TRADE_ROUTE_SYSTEM_UNREACHABLE);
              assertThat(problem.extraProperties())
                  .isEqualTo(Map.of("starSystems", List.of("Nyx")));
            });
  }

  private static RouteTerminal terminal(String name, String system) {
    return new RouteTerminal(
        id(name), id(system), LocationKind.SPACE_STATION, Set.of(), false, null, null);
  }
}
