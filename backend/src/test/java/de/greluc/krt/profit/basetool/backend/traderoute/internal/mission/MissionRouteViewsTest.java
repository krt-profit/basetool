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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteMission;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteUnit;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteStopTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteData;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDataSource;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.deviation.RouteDeviations;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FleetFlights;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What a mission route's list line tells whom about its ships (REQ-TRADE-100, REQ-TRADE-105). */
class MissionRouteViewsTest {

  private static final UUID MISSION = UUID.randomUUID();
  private static final UUID SHIP_TYPE = UUID.randomUUID();
  private static final UUID HANGAR_SHIP = UUID.randomUUID();
  private static final UUID UNIT = UUID.randomUUID();
  private static final RouteStopTimes TIMES =
      new RouteStopTimes(new KindMinutes(3, 3, 3, 3), new KindMinutes(1, 1, 1, 1));

  private final MissionRouteRepository routes = mock(MissionRouteRepository.class);
  private final MissionRouteBoard missions = mock(MissionRouteBoard.class);
  private final FleetBoards fleets = mock(FleetBoards.class);
  private final RouteDataSource source = mock(RouteDataSource.class);
  private final MissionRouteViews views =
      new MissionRouteViews(
          routes,
          missions,
          fleets,
          mock(ShipTypeRepository.class),
          source,
          new RouteDeviations(BoundProperties.defaults(TradeRouteProperties.class)),
          Clock.fixed(RouteWorld.NOW, ZoneOffset.UTC),
          mock(FleetFlights.class),
          new MissionFlyers(missions, mock(AuthHelperService.class)));

  private final FleetShip stored = ship(SHIP_TYPE, HANGAR_SHIP, 74, TestDrives.TS_2);

  private final MissionRoute route = new MissionRoute();

  @BeforeEach
  void setUp() {
    route.setId(UUID.randomUUID());
    route.setMissionId(MISSION);
    route.store(
        new RouteContent(
            RouteWorld.request(3, false)
                .withShips(List.of(stored.entry(null, 0, null)))
                .withStopTimes(TIMES),
            List.of(new RouteJobShip(SHIP_TYPE, null, 74, hold(74, TestDrives.TS_2), null)),
            new RandomRoutes().route(),
            "before"),
        List.of(stored.member(stored.entry(null, 0, null))),
        Instant.EPOCH);
    when(routes.findByMissionIdOrderByOrderIndexAscIdAsc(MISSION)).thenReturn(List.of(route));
    when(source.current()).thenReturn(new RouteWorld().terminals("A").data());
  }

  @Test
  void anotherDriveMarksTheShipForTheCircleOnly() {
    today(ship(SHIP_TYPE, HANGAR_SHIP, 74, TestDrives.BEACON));

    MissionRouteShip seen = shipFor(true);
    assertThat(seen.drive()).isNotNull();
    assertThat(seen.changes()).containsExactly(FleetChange.DRIVE_CHANGED);
    MissionRouteShip told = shipFor(false);
    assertThat(told.drive()).isNull();
    assertThat(told.changes()).isEmpty();
  }

  @Test
  void everyReaderSeesWhatBecameOfAShip() {
    today(ship(SHIP_TYPE, HANGAR_SHIP, 66, TestDrives.TS_2));
    assertThat(shipFor(false).changes()).containsExactly(FleetChange.CAPACITY_CHANGED);

    today(ship(SHIP_TYPE, UUID.randomUUID(), 74, TestDrives.TS_2));
    assertThat(shipFor(false).changes()).containsExactly(FleetChange.SHIP_SWAPPED);

    today(ship(null, null, 0, TestDrives.TS_2));
    assertThat(shipFor(false).changes()).containsExactly(FleetChange.SHIP_REMOVED);

    today(stored);
    assertThat(shipFor(false).changes()).isEmpty();
  }

  @Test
  void theStoredPlanShowsTodaysRatingsAndStaysAsItIsStored() {
    today(stored);
    when(missions.readable(MISSION))
        .thenReturn(new RouteMission(MISSION, "Haul", null, 0, false, false, false));
    MissionRoute route = routes.findByMissionIdOrderByOrderIndexAscIdAsc(MISSION).getFirst();
    when(routes.findByIdAndMissionId(route.getId(), MISSION)).thenReturn(Optional.of(route));
    TradeRoute before = route.getContent().getRoute();
    RouteData data = new RouteWorld().bugs(before.stops().getFirst().terminalId(), 4).data();
    when(source.current()).thenReturn(data);

    MissionRouteDetail read = views.read(MISSION, route.getId());
    TradeRoute plan = read.plan();

    assertThat(plan.stops().getFirst().bugs())
        .isNotNull()
        .returns(BigDecimal.valueOf(4), RatingAggregate::value);
    assertThat(plan.stops()).extracting(TradeRouteStop::danger).containsOnlyNulls();
    assertThat(plan.title()).isEqualTo(before.title());
    assertThat(read.maxStops()).isEqualTo(3);
    assertThat(route.getContent().getRoute()).isEqualTo(before);
  }

  @Test
  void aShipThatLeftTheHangarReadsTheSameOnceItIsForgotten() {
    List<FleetMember> named = route.getFleet();
    List<FleetMember> forgotten =
        named.stream().map(member -> member.without(Set.of(HANGAR_SHIP))).toList();
    assertThat(forgotten).extracting(FleetMember::hangarShipId).containsOnlyNulls();
    for (FleetShip ship :
        List.of(
            ship(SHIP_TYPE, null, 74, TestDrives.TS_2),
            ship(SHIP_TYPE, UUID.randomUUID(), 74, TestDrives.TS_2),
            ship(UUID.randomUUID(), null, 74, TestDrives.TS_2),
            ship(null, null, 0, TestDrives.TS_2))) {
      today(ship);
      for (boolean seesEquipment : List.of(true, false)) {
        route.setFleet(named);
        MissionRouteShip before = shipFor(seesEquipment);
        route.setFleet(forgotten);

        assertThat(shipFor(seesEquipment)).isEqualTo(before);
        assertThat(before.changes()).hasSize(1);
        assertThat(before.drive() == null).isNotEqualTo(seesEquipment);
      }
    }
  }

  private void today(FleetShip ship) {
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of(ship)));
  }

  private MissionRouteShip shipFor(boolean seesEquipment) {
    when(missions.readable(MISSION))
        .thenReturn(new RouteMission(MISSION, "Haul", null, 0, false, false, seesEquipment));
    return views.list(MISSION).routes().getFirst().ships().getFirst();
  }

  private static RouteShipValues hold(int scu, QuantumDrive drive) {
    return new RouteShipValues(
        scu, List.of(1, 8), false, RouteShipDrive.of(TestDrives.known(drive)));
  }

  private static FleetShip ship(UUID type, UUID hangarShip, int scu, QuantumDrive drive) {
    return new FleetShip(
        new RouteUnit(UNIT, "Alpha", type, hangarShip, null, hangarShip != null, false, false),
        "Hauler",
        null,
        hangarShip,
        hangarShip == null ? null : hold(scu, drive),
        scu,
        null);
  }
}
