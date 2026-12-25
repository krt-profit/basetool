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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelPlace;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

/** The routes a unit flies in turn (REQ-TRADE-103). */
class RouteChainsTest {

  private static final UUID ALPHA = UUID.randomUUID();
  private static final UUID BRAVO = UUID.randomUUID();
  private static final RouteShipDrive DRIVE = RouteShipDrive.of(TestDrives.known(TestDrives.TS_2));

  private final RandomRoutes made = new RandomRoutes();
  private final TravelGeometry geometry = mock(TravelGeometry.class);
  private final TravelLeg.Known flight = mock(TravelLeg.Known.class);

  @BeforeEach
  void setUp() {
    when(geometry.systemGraph()).thenReturn(mock(SystemGraph.class));
    when(flight.seconds()).thenReturn(120.0);
    when(flight.metres()).thenReturn(5e9);
    when(geometry.leg(any(), any(), any())).thenReturn(flight);
  }

  @Test
  void aUnitInTwoRoutesFliesOneTransferLegWithItsDrive() {
    MissionRoute first = route(ALPHA, BRAVO);
    MissionRoute second = route(BRAVO);

    List<RouteChain> chains = RouteChains.of(List.of(first, second), geometry);

    assertThat(chains).extracting(RouteChain::unitId).containsExactly(ALPHA, BRAVO);
    assertThat(chains.getFirst().transfers()).isEmpty();
    RouteChain chain = chains.getLast();
    assertThat(chain.links())
        .containsExactly(
            new RouteChain.Link(first.getId(), 1), new RouteChain.Link(second.getId(), 0));
    TradeRoute from = first.getContent().getRoute();
    TradeRoute to = second.getContent().getRoute();
    assertThat(chain.transfers())
        .containsExactly(
            new RouteChain.Transfer(
                from.stops().getLast().terminalName(),
                to.stops().getFirst().terminalName(),
                120.0,
                5e9));
    assertThat(chain.seconds())
        .isEqualTo(first.getContent().getSeconds() + second.getContent().getSeconds() + 120.0);
    ArgumentCaptor<TravelConditions> conditions = ArgumentCaptor.captor();
    Mockito.verify(geometry)
        .leg(
            Mockito.eq(new TravelPlace.Terminal(from.stops().getLast().terminalId())),
            Mockito.eq(new TravelPlace.Terminal(to.stops().getFirst().terminalId())),
            conditions.capture());
    assertThat(conditions.getValue().drives()).containsExactly(DRIVE.values());
  }

  @Test
  void anUnknownTransferLeavesTheTotalOpen() {
    when(geometry.leg(any(), any(), any())).thenReturn(mock(TravelLeg.Unknown.class));

    RouteChain chain = RouteChains.of(List.of(route(ALPHA), route(ALPHA)), geometry).getFirst();

    assertThat(chain.transfers()).singleElement().returns(null, RouteChain.Transfer::seconds);
    assertThat(chain.seconds()).isNull();
  }

  private MissionRoute route(UUID... units) {
    MissionRoute route = new MissionRoute();
    route.setId(UUID.randomUUID());
    route.store(
        new RouteContent(
            RouteWorld.request(3, false),
            Stream.of(units)
                .map(_ ->
                    new RouteJobShip(
                        UUID.randomUUID(),
                        null,
                        64,
                        new RouteShipValues(64, List.of(), false, DRIVE),
                        null))
                .toList(),
            made.route(),
            "data"),
        Stream.of(units).map(unit -> new FleetMember(unit, "Unit", null, null, 0, null)).toList(),
        Instant.EPOCH);
    return route;
  }
}
