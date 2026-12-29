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
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutReach;
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutSight;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteMission;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteUnit;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteStopTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteData;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDataSource;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.deviation.RouteDeviations;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FleetFlights;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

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
  private final RouteDeviations deviations =
      spy(new RouteDeviations(BoundProperties.defaults(TradeRouteProperties.class)));
  private final MissionRouteViews views =
      new MissionRouteViews(
          routes,
          missions,
          fleets,
          mock(ShipTypeRepository.class),
          source,
          deviations,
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

    MissionRouteShip seen = shipFor(LoadoutReach.MISSION);
    assertThat(seen.drive()).isNotNull();
    assertThat(seen.changes()).containsExactly(FleetChange.DRIVE_CHANGED);
    MissionRouteShip told = shipFor(LoadoutReach.OWN);
    assertThat(told.drive()).isNull();
    assertThat(told.changes()).isEmpty();
  }

  @Test
  void theOwnerSeesTheDriveOfTheirOwnShipOutsideTheCircle() {
    today(ship(SHIP_TYPE, HANGAR_SHIP, 74, TestDrives.BEACON));
    assertThat(shipFor(LoadoutReach.OWN, HANGAR_SHIP).drive())
        .isEqualTo(shipFor(LoadoutReach.MISSION).drive())
        .isNotNull();
    assertThat(shipFor(LoadoutReach.OWN, HANGAR_SHIP).changes())
        .containsExactly(FleetChange.DRIVE_CHANGED);

    today(FleetShips.offRoster(stored));
    assertThat(shipFor(LoadoutReach.OWN, HANGAR_SHIP).drive()).isNotNull();
  }

  @ParameterizedTest
  @EnumSource(names = {"MISSION", "OWN"})
  void theOwnerSeesTheDriveOfTheStoredShipWhateverTheUnitCarriesToday(LoadoutReach reach) {
    UUID other = UUID.randomUUID();
    today(ship(SHIP_TYPE, other, 74, TestDrives.TS_2));
    MissionRouteShip seen = shipFor(reach, HANGAR_SHIP);
    assertThat(seen.drive()).isNotNull();
    assertThat(seen.changes()).containsExactly(FleetChange.SHIP_SWAPPED);
    assertThat(shipFor(reach, other).drive()).isNull();

    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of()));
    assertThat(shipFor(reach, HANGAR_SHIP).drive()).isNotNull();
    assertThat(listed(true, reach, HANGAR_SHIP).routes().getFirst().ships().getFirst().drive())
        .isNotNull();
  }

  @Test
  void theCircleSeesALoadoutOnlyWhileItsOwnerIsOnTheRosterAndTheUnitCarriesTheShip() {
    today(stored);
    assertThat(shipFor(LoadoutReach.MISSION).drive()).isNotNull();

    today(FleetShips.offRoster(stored));
    assertThat(shipFor(LoadoutReach.MISSION).drive()).isNull();
    assertThat(shipFor(LoadoutReach.EVERY).drive()).isNotNull();

    today(ship(SHIP_TYPE, UUID.randomUUID(), 74, TestDrives.TS_2));
    assertThat(shipFor(LoadoutReach.MISSION).drive()).isNull();
    assertThat(shipFor(LoadoutReach.EVERY).drive()).isNotNull();

    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of()));
    assertThat(shipFor(LoadoutReach.MISSION).drive()).isNull();
    assertThat(shipFor(LoadoutReach.EVERY).drive()).isNotNull();
  }

  @Test
  void everyReaderSeesWhatBecameOfAShip() {
    today(ship(SHIP_TYPE, HANGAR_SHIP, 66, TestDrives.TS_2));
    assertThat(shipFor(LoadoutReach.OWN).changes()).containsExactly(FleetChange.CAPACITY_CHANGED);

    today(ship(SHIP_TYPE, UUID.randomUUID(), 74, TestDrives.TS_2));
    assertThat(shipFor(LoadoutReach.OWN).changes()).containsExactly(FleetChange.SHIP_SWAPPED);

    today(ship(null, null, 0, TestDrives.TS_2));
    assertThat(shipFor(LoadoutReach.OWN).changes()).containsExactly(FleetChange.SHIP_REMOVED);

    today(stored);
    assertThat(shipFor(LoadoutReach.OWN).changes()).isEmpty();
  }

  @Test
  void everyReaderLearnsThatTheHoldIsEstimated() {
    today(stored);
    assertThat(shipFor(LoadoutReach.OWN).scuEstimated()).isFalse();

    RouteContent plan = route.getContent();
    RouteShipValues guessed = new RouteShipValues(74, List.of(1, 8), true, null);
    route.store(
        new RouteContent(
            plan.getRequest(),
            List.of(new RouteJobShip(SHIP_TYPE, null, 74, guessed, null)),
            plan.getRoute(),
            "before"),
        route.getFleet(),
        Instant.EPOCH);

    assertThat(shipFor(LoadoutReach.OWN).scuEstimated()).isTrue();
    assertThat(shipFor(LoadoutReach.MISSION).scuEstimated()).isTrue();
  }

  @Test
  void onlyTheCircleAndTheOwnerSeeThatALoadoutLeavesNoRoom() {
    today(ship(SHIP_TYPE, HANGAR_SHIP, 0, TestDrives.TS_2, FleetObstacle.NO_CARGO_IN_LOADOUT));

    assertThat(unitFor(LoadoutReach.MISSION).obstacle())
        .isEqualTo(FleetObstacle.NO_CARGO_IN_LOADOUT);
    assertThat(unitFor(LoadoutReach.OWN).obstacle()).isEqualTo(FleetObstacle.NO_CARGO);

    assertThat(unitFor(LoadoutReach.OWN, HANGAR_SHIP).obstacle())
        .isEqualTo(FleetObstacle.NO_CARGO_IN_LOADOUT);

    today(ship(null, null, 0, TestDrives.TS_2, FleetObstacle.NO_SHIP));
    assertThat(unitFor(LoadoutReach.OWN).obstacle()).isEqualTo(FleetObstacle.NO_SHIP);
  }

  @Test
  void aPlanWithoutAFleetTellsNobodyOfALoadout() {
    RouteContent plan = route.getContent();
    RouteShipDrive guessed =
        new RouteShipDrive(
            null,
            DriveSource.FACTORY,
            false,
            Set.of(DriveEstimate.STALE_LOADOUT_ENTRY),
            TestDrives.TS_2,
            null);
    RouteShipValues values = new RouteShipValues(74, List.of(1, 8), false, guessed);
    RouteContent found =
        new RouteContent(
            plan.getRequest()
                .withShips(
                    List.of(
                        new RouteShipEntry(SHIP_TYPE, null, null, null, 0, null, null, values))),
            List.of(new RouteJobShip(SHIP_TYPE, null, 74, values, null)),
            plan.getRoute(),
            "before");
    today(stored);

    route.store(found, route.getFleet(), Instant.EPOCH);
    MissionRouteShip seen = shipFor(LoadoutReach.MISSION);
    assertThat(seen.drive()).isEqualTo(guessed);
    assertThat(seen.changes()).isEmpty();
    assertThat(shipFor(LoadoutReach.OWN).drive()).isNull();

    route.store(found, List.of(), Instant.EPOCH);
    assertThat(shipFor(LoadoutReach.OWN).drive().estimates())
        .containsExactly(DriveEstimate.FACTORY_DRIVE_ASSUMED);
    assertThat(route.getContent().getRequest().ships().getFirst().values().drive().estimates())
        .containsExactly(DriveEstimate.FACTORY_DRIVE_ASSUMED);
  }

  @ParameterizedTest
  @EnumSource
  void aMissionThatIsOverShowsOnlyWhatWasPlanned(LoadoutReach reach) {
    doReturn(BigDecimal.TEN).when(deviations).largestPriceChange(any(), any());
    FleetShip other = ship(UUID.randomUUID(), UUID.randomUUID(), 12, TestDrives.BEACON);
    today(
        new FleetShip(
            new RouteUnit(
                UNIT, "Renamed", other.unit().shipTypeId(), other.hangarShipId(), null, false),
            "Other",
            null,
            other.hangarShipId(),
            other.values(),
            12,
            null));

    MissionRoutesResponse open = listed(false, reach);
    assertThat(open.frozen()).isFalse();
    assertThat(open.routes().getFirst().fleetChanged()).isTrue();
    assertThat(open.routes().getFirst().priceChangePercent()).isEqualTo(BigDecimal.TEN);
    assertThat(open.routes().getFirst().ships().getFirst().unitName()).isEqualTo("Renamed");

    MissionRoutesResponse over = listed(true, reach);
    assertThat(over.frozen()).isTrue();
    MissionRouteSummary summary = over.routes().getFirst();
    assertThat(summary.fleetChanged()).isFalse();
    assertThat(summary.priceChangePercent()).isNull();
    MissionRouteShip planned = summary.ships().getFirst();
    assertThat(planned.changes()).isEmpty();
    assertThat(planned.shipTypeId()).isEqualTo(SHIP_TYPE);
    assertThat(planned.unitName()).isEqualTo("Alpha");
    assertThat(planned.plannedScu()).isEqualTo(74);
    assertThat(planned.drive() != null).isEqualTo(reach == LoadoutReach.EVERY);
    assertThat(views.read(MISSION, route.getId()).summary()).isEqualTo(summary);
  }

  private MissionRoutesResponse listed(boolean finished, LoadoutReach reach, UUID... own) {
    when(missions.readable(MISSION))
        .thenReturn(new RouteMission(MISSION, "Haul", null, 0, finished, false, sight(reach, own)));
    when(routes.findByIdAndMissionId(route.getId(), MISSION)).thenReturn(Optional.of(route));
    return views.list(MISSION);
  }

  @Test
  void theStoredPlanShowsTodaysRatingsAndStaysAsItIsStored() {
    today(stored);
    when(missions.readable(MISSION))
        .thenReturn(
            new RouteMission(MISSION, "Haul", null, 0, false, false, sight(LoadoutReach.OWN)));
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

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aRouteShowsRatingsUntilItsMissionIsOver(boolean over) {
    today(stored);
    RouteContent content = route.getContent();
    TradeRoute before = content.getRoute();
    UUID terminal = before.stops().getFirst().terminalId();
    RatingAggregate old =
        new RatingAggregate(RatingObject.bugs(terminal), BigDecimal.valueOf(5), 3, 1, null);
    Set<StopViolation> broken =
        Set.of(StopViolation.DANGER, StopViolation.BUGS, StopViolation.EXCLUDED);
    TradeRoute rated =
        before.withStops(
            before.stops().stream()
                .map(stop ->
                    stop.withDanger(old)
                        .withBugs(old)
                        .withViolations(broken)
                        .withTrades(
                            stop.trades().stream()
                                .map(trade -> trade.withAvailability(old))
                                .toList()))
                .toList());
    route.store(
        new RouteContent(content.getRequest(), content.getShips(), rated, "before"),
        route.getFleet(),
        Instant.EPOCH);
    when(missions.readable(MISSION))
        .thenReturn(
            new RouteMission(MISSION, "Haul", null, 0, over, false, sight(LoadoutReach.OWN)));
    when(routes.findByIdAndMissionId(route.getId(), MISSION)).thenReturn(Optional.of(route));
    RouteData data = new RouteWorld().bugs(terminal, 4).data();
    when(source.current()).thenReturn(data);

    MissionRouteDetail read = views.read(MISSION, route.getId());

    assertThat(read.frozen()).isEqualTo(over);
    assertThat(read.plan().stops().getFirst().bugs() == null).isEqualTo(over);
    assertThat(read.plan().stops())
        .allSatisfy(stop -> {
          assertThat(stop.danger()).isNull();
          assertThat(stop.violations()).containsExactly(StopViolation.EXCLUDED);
          assertThat(stop.trades()).extracting(TradeRouteTrade::availability).containsOnlyNulls();
        });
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
      for (LoadoutReach reach : LoadoutReach.values()) {
        route.setFleet(named);
        MissionRouteShip before = shipFor(reach);
        route.setFleet(forgotten);

        assertThat(shipFor(reach)).isEqualTo(before);
        assertThat(before.changes()).hasSize(1);
        assertThat(before.drive() != null).isEqualTo(reach == LoadoutReach.EVERY);
      }
    }
  }

  private void today(FleetShip ship) {
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of(ship)));
  }

  private MissionRouteShip shipFor(LoadoutReach reach, UUID... own) {
    when(missions.readable(MISSION))
        .thenReturn(new RouteMission(MISSION, "Haul", null, 0, false, false, sight(reach, own)));
    return views.list(MISSION).routes().getFirst().ships().getFirst();
  }

  private MissionFleetUnit unitFor(LoadoutReach reach, UUID... own) {
    when(missions.readable(MISSION))
        .thenReturn(new RouteMission(MISSION, "Haul", null, 0, false, false, sight(reach, own)));
    return views.list(MISSION).units().getFirst();
  }

  private static LoadoutSight sight(LoadoutReach reach, UUID... own) {
    return new LoadoutSight(reach, Set.of(own));
  }

  private static RouteShipValues hold(int scu, QuantumDrive drive) {
    return new RouteShipValues(
        scu, List.of(1, 8), false, RouteShipDrive.of(TestDrives.known(drive)));
  }

  private static FleetShip ship(UUID type, UUID hangarShip, int scu, QuantumDrive drive) {
    return ship(type, hangarShip, scu, drive, null);
  }

  private static FleetShip ship(
      UUID type, UUID hangarShip, int scu, QuantumDrive drive, FleetObstacle obstacle) {
    return new FleetShip(
        new RouteUnit(UNIT, "Alpha", type, hangarShip, null, false),
        "Hauler",
        null,
        hangarShip,
        hangarShip == null ? null : hold(scu, drive),
        scu,
        obstacle);
  }
}
