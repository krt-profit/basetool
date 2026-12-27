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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutReach;
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutSight;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteMission;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ConcealedDrives;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownUnit;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.MissionFlightDesk.Seat;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.MissionFlightDesk.ShipToday;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** What describing the caller's part in a mission flight reads of the mission's fleet. */
@ExtendWith(MockitoExtension.class)
class MissionFlightDeskServiceTest {

  private static final UUID ROUTE = UUID.randomUUID();
  private static final UUID MISSION = UUID.randomUUID();
  private static final RouteJobShip SHIP =
      new RouteJobShip(
          UUID.randomUUID(), null, 100, new RouteShipValues(100, List.of(), false, null), null);

  @Mock private MissionRouteRepository routes;
  @Mock private MissionRouteBoard missions;
  @Mock private FleetBoards fleets;
  @Mock private MissionFlightAudit audit;
  @Mock private MissionFlyers flyers;
  @InjectMocks private MissionFlightDeskService desk;

  @BeforeEach
  void setUp() {
    when(routes.findMissionId(ROUTE)).thenReturn(Optional.of(MISSION));
    when(routes.findName(ROUTE)).thenReturn(Optional.of("Haul"));
    RouteMission mission =
        new RouteMission(
            MISSION, "Flight", null, 0, false, false, new LoadoutSight(LoadoutReach.OWN, Set.of()));
    when(missions.readable(MISSION)).thenReturn(mission);
    when(flyers.caller(mission)).thenReturn(new MissionFlyer(false, Set.of()));
  }

  @Test
  void aFleetOfShipTypesNeedsNoBoard() {
    Seat seat = seatWith(null, ConcealedDrives.NONE);

    assertThat(seat.concealed()).isEqualTo(ConcealedDrives.NONE);
    assertThat(seat.ships()).containsExactly(new ShipToday(false, false, null));
    verify(fleets, never()).read(any());
  }

  @Test
  void aLoadoutIsComparedAndConcealedWithOneReadOfTheBoard() {
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of()));
    ConcealedDrives loadouts = new ConcealedDrives(Set.of(0));

    Seat seat = seatWith(UUID.randomUUID(), loadouts);

    assertThat(seat.concealed()).isEqualTo(loadouts);
    assertThat(seat.ships()).containsExactly(new ShipToday(true, false, null));
    verify(fleets).read(MISSION);
  }

  @NotNull
  private Seat seatWith(@Nullable UUID hangarShip, @NotNull ConcealedDrives loadouts) {
    FlownUnit unit = new FlownUnit(UUID.randomUUID(), hangarShip, false, false);
    return desk.seatOf(ROUTE, List.of(unit), List.of(SHIP), loadouts);
  }
}
