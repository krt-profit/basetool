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
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpTunnelSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueReader;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCommodityFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlaceFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQueries;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.Avoidances;
import de.greluc.krt.profit.basetool.backend.travel.api.AvoidedConnection;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.RouteAvoidances;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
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
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What the avoidances and the ship size take out of a request (REQ-TRADE-029, REQ-TRADE-031). */
class RouteReachabilityTest {

  private static final UUID HOME = id("home");
  private static final UUID GATEWAY = id("gateway");
  private static final UUID FAR = id("far");
  private static final UUID FAR_GATEWAY = id("far gateway");
  private static final RouteSnapshot SNAPSHOT =
      new RouteSnapshot(
          Set.of(id("stanton"), id("nyx")),
          Stream.of(
                  terminal(HOME, "stanton"),
                  terminal(GATEWAY, "stanton"),
                  terminal(FAR, "nyx"),
                  terminal(FAR_GATEWAY, "nyx"))
              .collect(Collectors.toMap(RouteTerminal::id, Function.identity())),
          Set.of(),
          Map.of(),
          RouteQueries.LOADING,
          List.of(),
          RouteRatings.NONE);

  private final StarmapGeometry geometry =
      StarmapGeometry.of(
          new TravelFactsBuilder()
              .tunnel("stanton", "nyx")
              .gateway(gate("stanton", "nyx"), "jump point")
              .jumpPoint("jump point", 1, JumpTunnelSize.L)
              .terminal("home", "home orbit")
              .terminal("gateway", gate("stanton", "nyx"))
              .terminal("gateway office", gate("stanton", "nyx"))
              .in("nyx")
              .terminal("far", "far orbit")
              .terminal("far gateway", gate("nyx", "stanton"))
              .build(),
          new TravelTimes(10, 300));
  private final TradeCatalogueReader catalogue = mock(TradeCatalogueReader.class);
  private final RouteReachability reachability = new RouteReachability(catalogue);

  @BeforeEach
  void setUp() {
    lenient()
        .when(catalogue.starSystemNames(any()))
        .thenReturn(Map.of(id("stanton"), "Stanton", id("nyx"), "Nyx"));
  }

  @Test
  @DisplayName("without an avoidance a request stays as it is")
  void anOpenRequestStaysAsItIs() {
    RouteQuery query = query(HOME, FAR, Set.of(GATEWAY));

    assertThat(restrict(query, Avoidances.NONE)).isEqualTo(query);
  }

  @Test
  @DisplayName("an avoided connection without a tunnel is left out, a present one stays")
  void aConnectionWithoutATunnelIsLeftOut() {
    AvoidedConnection present =
        new AvoidedConnection(id(gate("stanton", "nyx")), id(gate("nyx", "stanton")));
    AvoidedConnection gone =
        new AvoidedConnection(id(gate("stanton", "nyx")), id(gate("pyro", "stanton")));

    assertThat(
            RouteReachability.existing(
                new RouteAvoidances(Set.of(present, gone), Set.of(id("nyx"))),
                geometry.systemGraph(),
                Set.of()))
        .isEqualTo(new RouteAvoidances(Set.of(present), Set.of(id("nyx"))));
  }

  @Test
  @DisplayName("the terminals of an avoided gateway count as excluded")
  void anAvoidedGatewayIsExcluded() {
    assertThat(restrict(query(HOME, null, Set.of()), avoiding()).excludedTerminalIds())
        .containsExactlyInAnyOrder(GATEWAY, FAR_GATEWAY);
  }

  @Test
  @DisplayName("a forced terminal at an avoided gateway does not count, unless the route has it")
  void aForcedTerminalAtAnAvoidedGatewayDoesNotCount() {
    Set<UUID> forced = Set.of(HOME, GATEWAY);

    assertThat(counting(forced, Set.of(), avoiding())).containsExactly(HOME);
    assertThat(counting(forced, Set.of(GATEWAY), avoiding())).isEqualTo(forced);
    assertThat(counting(forced, Set.of(), Avoidances.NONE)).isEqualTo(forced);
  }

  @Test
  @DisplayName("a stop of an edited route stays although its gateway is avoided")
  void aStandingStopIsNotExcluded() {
    RouteQuery query = query(HOME, null, Set.of(GATEWAY));

    assertThat(
            reachability
                .restrict(query, Set.of(GATEWAY), under(avoiding()), SNAPSHOT, geometry)
                .excludedTerminalIds())
        .containsExactly(FAR_GATEWAY);
  }

  @Test
  @DisplayName("a forced terminal at an avoided gateway inside an avoided system is refused")
  void anAvoidedSystemRefusesItsGatewaysToo() {
    Avoidances both = new Avoidances(Set.of(connection("stanton", "nyx")), Set.of(id("nyx")));

    refusesNyx(query(HOME, null, Set.of(FAR_GATEWAY)), under(both));
    refusesNyx(query(null, null, Set.of(FAR_GATEWAY)), under(both));
  }

  @Test
  @DisplayName("the terminals of an avoided system count as excluded")
  void anAvoidedSystemIsExcluded() {
    assertThat(restrict(query(HOME, null, Set.of()), avoidingNyx()).excludedTerminalIds())
        .containsExactlyInAnyOrder(FAR, FAR_GATEWAY);
  }

  @Test
  @DisplayName("a forced terminal out of reach is refused with its system's name")
  void anUnreachableForcedTerminalIsRefused() {
    refusesNyx(query(HOME, null, Set.of(FAR)), under(avoiding()));
    refusesNyx(query(HOME, null, Set.of(FAR)), under(avoidingNyx()));
    refusesNyx(query(HOME, FAR, Set.of()), under(avoiding()));
    refusesNyx(query(null, null, Set.of(FAR)), under(avoidingNyx()));
  }

  @Test
  @DisplayName("a tunnel too small for the largest ship cuts a terminal off")
  void aShipTooLargeForTheTunnelIsRefused() {
    RouteQuery query = query(HOME, FAR, Set.of());
    TravelConditions large = under(Avoidances.NONE).withLargestShip(LandingPadSize.L);

    assertThat(reachability.restrict(query, Set.of(), large, SNAPSHOT, geometry)).isEqualTo(query);
    refusesNyx(query, large.withLargestShip(LandingPadSize.XL));
  }

  @Test
  @DisplayName("a convoy flies each drive once and at the size of its largest ship")
  void aConvoyFliesUnderItsHardestConditions() {
    FlyingShip small = ship(TestDrives.BEACON, LandingPadSize.S);
    FlyingShip large = ship(TestDrives.TS_2, LandingPadSize.L);
    FlyingShip unsized = ship(TestDrives.TS_2, null);

    assertThat(FlyingShip.conditionsOf(List.of(small, large, unsized), avoiding()))
        .isEqualTo(
            new TravelConditions(
                List.of(TestDrives.BEACON, TestDrives.TS_2), avoiding(), LandingPadSize.L));
    assertThat(FlyingShip.conditionsOf(List.of(small, ship(null, null)), Avoidances.NONE))
        .isEqualTo(new TravelConditions(List.of(), Avoidances.NONE, LandingPadSize.S));
  }

  private RouteQuery restrict(RouteQuery query, Avoidances avoided) {
    return reachability.restrict(query, Set.of(), under(avoided), SNAPSHOT, geometry);
  }

  private Set<UUID> counting(Set<UUID> forced, Set<UUID> standing, Avoidances avoided) {
    return RouteReachability.counting(forced, standing, avoided, SNAPSHOT, geometry);
  }

  private void refusesNyx(RouteQuery query, TravelConditions conditions) {
    assertThatThrownBy(() -> reachability.restrict(query, Set.of(), conditions, SNAPSHOT, geometry))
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

  private static TravelConditions under(Avoidances avoided) {
    return TravelConditions.with(List.of(TestDrives.TS_2)).withAvoided(avoided);
  }

  private static Avoidances avoiding() {
    return new Avoidances(Set.of(connection("stanton", "nyx")), Set.of());
  }

  private static Avoidances avoidingNyx() {
    return new Avoidances(Set.of(), Set.of(id("nyx")));
  }

  private static RouteTerminal terminal(UUID terminal, String system) {
    return new RouteTerminal(
        terminal, id(system), null, LocationKind.SPACE_STATION, Set.of(), null, false, null, null);
  }

  private static FlyingShip ship(@Nullable QuantumDrive drive, @Nullable LandingPadSize size) {
    return new FlyingShip(
        new RouteShip(id("type"), 100, null, drive != null, List.of()),
        null,
        RouteWorld.hold(100),
        drive == null ? null : TestDrives.known(drive),
        size,
        null);
  }

  private static RouteQuery query(@Nullable UUID start, @Nullable UUID end, Set<UUID> forced) {
    return new RouteQuery(
        List.of(ship(TestDrives.TS_2, null).ship()),
        3,
        false,
        start,
        end,
        RouteObjective.PROFIT_PER_HOUR,
        null,
        null,
        RoutePlaceFilters.DEFAULT,
        forced,
        Set.of(),
        Map.of(),
        RouteCommodityFilters.DEFAULT,
        RouteOfferFilters.DEFAULT,
        RouteQueries.OVERHEADS,
        1);
  }
}
