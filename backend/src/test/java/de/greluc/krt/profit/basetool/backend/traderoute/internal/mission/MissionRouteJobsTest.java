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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteMission;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteUnit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteStopTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ConcealedDrives;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteComputation;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSettings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TypeDrives;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.ReopenedRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteEcho;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteEdits;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteReopening;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.StoredRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobBudget;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteSearches;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteTask;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;

/** What a mission route's jobs compute with and tell whom (REQ-TRADE-100 to REQ-TRADE-105). */
class MissionRouteJobsTest {

  private static final UUID MISSION = UUID.randomUUID();
  private static final UUID ROUTE = UUID.randomUUID();
  private static final UUID SHIP_TYPE = UUID.randomUUID();
  private static final UUID HANGAR_SHIP = UUID.randomUUID();
  private static final JobOwner CALLER = new JobOwner(UUID.randomUUID(), RouteJobChannel.WEB);
  private static final RouteShipDrive CRAFTED =
      RouteShipDrive.of(TestDrives.known(TestDrives.TS_2));
  private static final ShipDrive.Known FACTORY = TestDrives.known(TestDrives.BEACON);
  private static final RouteStopTimes TIMES =
      new RouteStopTimes(new KindMinutes(3, 3, 3, 3), new KindMinutes(1, 1, 1, 1));

  private static final TradeRouteProperties TWO_STOPS_AT_MOST =
      TradeRouteSettings.withLimits(2, 10);
  private static final RouteWorld WORLD =
      new RouteWorld()
          .terminals("A", "B", "C")
          .sells("A", "ore", 100)
          .buys("B", "ore", 150)
          .ship(100, null);

  private final MissionRouteRepository routes = mock(MissionRouteRepository.class);
  private final MissionRouteBoard missions = mock(MissionRouteBoard.class);
  private final FleetBoards fleets = mock(FleetBoards.class);
  private final RouteReopening reopening = mock(RouteReopening.class);
  private final RouteSearches searches = mock(RouteSearches.class);
  private final RouteEdits edits = mock(RouteEdits.class);
  private final ShipDrives drives = mock(ShipDrives.class);
  private final MissionRouteJobs jobs =
      new MissionRouteJobs(
          routes,
          missions,
          fleets,
          reopening,
          searches,
          edits,
          new TypeDrives(drives),
          WORLD.resolver(TWO_STOPS_AT_MOST));

  private final FleetShip alpha = ship("Alpha", HANGAR_SHIP, CRAFTED, null);
  private final FleetShip bravo = ship("Bravo", null, null, null);
  private final FleetShip escort = ship("Escort", null, null, FleetObstacle.NO_SHIP);

  @BeforeEach
  void setUp() {
    MissionRoute route = new MissionRoute();
    route.setId(ROUTE);
    route.setMissionId(MISSION);
    route.store(
        new RouteContent(
            RouteWorld.request(3, false)
                .withShips(List.of(alpha.entry(7_000L, 2, null)))
                .withStopTimes(TIMES),
            List.of(new RouteJobShip(SHIP_TYPE, null, 72, hold(CRAFTED), null)),
            new RandomRoutes().route(),
            "before"),
        List.of(alpha.member(alpha.entry(7_000L, 2, null))),
        Instant.EPOCH);
    when(routes.findByIdAndMissionId(ROUTE, MISSION)).thenReturn(Optional.of(route));
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of(alpha, bravo, escort)));
    when(drives.effectiveOf(any())).thenReturn(List.of(FACTORY));
    ReopenedRoute opened = new ReopenedRoute(mock(RouteJob.class), ReopenedRoute.State.COMPUTABLE);
    when(reopening.reopen(any(StoredRoute.class), eq(CALLER), any(RouteEcho.class)))
        .thenReturn(opened);
  }

  @Test
  void theCircleOpensTheRouteWithTheLoadoutsDriveAndTheRoutesStopTimes() {
    readAs(true);

    jobs.open(CALLER, MISSION, ROUTE);

    assertThat(echo()).isEqualTo(RouteEcho.FULL);
    RouteRequest asked = opened().content().getRequest();
    assertThat(asked.stopTimes()).isEqualTo(TIMES);
    assertThat(asked.ships()).containsExactly(alpha.entry(7_000L, 2, null));
  }

  @Test
  void aReaderOutsideTheCircleGetsACheckThatNamesNoLoadoutDrive() {
    readAs(false);

    jobs.open(CALLER, MISSION, ROUTE);

    assertThat(echo()).isEqualTo(new RouteEcho(RouteJobKind.CHECK, new ConcealedDrives(Set.of(0))));
    assertThat(opened().content().getShips().getFirst().values().drive()).isNull();
  }

  @Test
  void aCopyForAReaderOutsideTheCircleFliesTheTypesDriveAndKeepsTheHold() {
    readAs(false);

    jobs.copy(CALLER, MISSION, ROUTE);

    assertThat(echo()).isEqualTo(RouteEcho.FULL);
    RouteShipEntry copied = opened().content().getRequest().ships().getFirst();
    assertThat(copied.hangarShipId()).isNull();
    assertThat(copied.values()).isEqualTo(hold(RouteShipDrive.of(FACTORY)));
    assertThat(opened().content().getShips().getFirst().values().drive()).isNull();
  }

  @Test
  void aFleetThatLostItsShipsIsComputedWithTheStoredOnes() {
    readAs(false);
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of(bravo)));

    jobs.open(CALLER, MISSION, ROUTE);

    assertThat(opened().content().getRequest().ships())
        .containsExactly(alpha.entry(7_000L, 2, null));
    assertThat(echo().concealed().entries()).containsExactly(0);
  }

  @Test
  void aManagerPlansAnotherFleetWithOtherStopTimes() {
    manage();
    RouteStopTimes longer = new RouteStopTimes(new KindMinutes(9, 9, 9, 9), null);

    jobs.plan(
        CALLER,
        MISSION,
        ROUTE,
        new MissionRoutePlanRequest(
            List.of(new MissionFleetEntry(bravo.unit().id(), 5L, 1, null)), longer));

    RouteRequest asked = opened().content().getRequest();
    assertThat(asked.ships()).containsExactly(bravo.entry(5L, 1, null));
    assertThat(asked.stopTimes()).isEqualTo(longer);
  }

  @Test
  void aCallerWhoMayNotManageTheMissionStartsNoJob() {
    when(missions.manageable(MISSION)).thenThrow(new AccessDeniedException("refused"));

    assertThatThrownBy(
            () -> jobs.plan(CALLER, MISSION, ROUTE, new MissionRoutePlanRequest(null, null)))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> jobs.search(CALLER, MISSION, searchFor(alpha.unit().id())))
        .isInstanceOf(AccessDeniedException.class);

    verifyNoInteractions(reopening, searches, edits);
  }

  @Test
  void aUnitWithAnObstacleOrOfAnotherMissionIsRefused() {
    manage();

    assertThatThrownBy(() -> jobs.search(CALLER, MISSION, searchFor(escort.unit().id())))
        .isInstanceOf(TradeRouteProblemException.class)
        .hasMessage("error.traderoute.fleet.noShip");
    assertThatThrownBy(() -> jobs.search(CALLER, MISSION, searchFor(UUID.randomUUID())))
        .isInstanceOf(TradeRouteProblemException.class)
        .hasMessage("error.traderoute.unknown.missionUnit");
    verify(searches, never()).search(any(), any());
  }

  @Test
  void aFleetSearchTakesTheRoutesRequestWithTheFleetAsShips() {
    manage();

    jobs.search(CALLER, MISSION, searchFor(bravo.unit().id()));

    ArgumentCaptor<RouteRequest> asked = ArgumentCaptor.captor();
    verify(searches).search(asked.capture(), eq(CALLER));
    assertThat(asked.getValue().ships()).containsExactly(bravo.entry(null, 0, null));
    assertThat(asked.getValue().stopTimes()).isEqualTo(TIMES);
  }

  @Test
  void aFleetSearchForMoreStopsThanASearchPlansTodayIsLoweredToThem() {
    manage();
    RouteJobs started = mock(RouteJobs.class);
    RouteSearches real =
        new RouteSearches(
            mock(JobBudget.class),
            WORLD.resolver(TWO_STOPS_AT_MOST),
            new RouteComputation(TWO_STOPS_AT_MOST),
            new RouteDescriber(WORLD),
            started,
            TWO_STOPS_AT_MOST);
    when(searches.search(any(), any()))
        .thenAnswer(call -> real.search(call.getArgument(0), call.getArgument(1)));

    jobs.search(CALLER, MISSION, searchFor(bravo.unit().id()));

    ArgumentCaptor<RouteTask> task = ArgumentCaptor.captor();
    verify(started).start(task.capture(), eq(CALLER));
    assertThat(task.getValue().request().maxStops()).isEqualTo(2);
    RouteRequest typed = RouteWorld.request(3, false);
    assertThatThrownBy(() -> real.search(typed, CALLER))
        .isInstanceOf(TradeRouteProblemException.class)
        .hasMessage("error.traderoute.stops.aboveSearchLimit");
  }

  @Test
  void aFleetSearchWithPinnedStopsKeepsThemInTheRoute() {
    manage();
    TradeRoute plan = storedPlan();
    Set<UUID> pinned = Set.of(plan.stops().getFirst().terminalId());

    jobs.search(CALLER, MISSION, searchFor(bravo.unit().id(), pinned));

    ArgumentCaptor<RouteRequest> asked = ArgumentCaptor.captor();
    verify(edits).optimise(asked.capture(), eq(plan), eq(pinned), eq(CALLER));
    assertThat(asked.getValue().ships()).containsExactly(bravo.entry(null, 0, null));
    verify(searches, never()).search(any(), any());
  }

  @Test
  void aPinnedTerminalThatIsNoStopOfTheRouteIsRefused() {
    manage();
    UUID elsewhere = UUID.randomUUID();

    assertThatThrownBy(
            () -> jobs.search(CALLER, MISSION, searchFor(bravo.unit().id(), Set.of(elsewhere))))
        .isInstanceOf(TradeRouteProblemException.class)
        .hasMessage("error.traderoute.unknown.terminal");
    verify(edits, never()).optimise(any(), any(), any(), any());
  }

  @Test
  void stopsCannotBePinnedWithoutARoute() {
    MissionRouteSearchRequest request =
        new MissionRouteSearchRequest(
            List.of(new MissionFleetEntry(bravo.unit().id(), null, 0, null)),
            null,
            Set.of(UUID.randomUUID()));

    assertThat(request.isPinnedOnRoute()).isFalse();
    assertThat(searchFor(bravo.unit().id()).isPinnedOnRoute()).isTrue();
  }

  private TradeRoute storedPlan() {
    return routes.findByIdAndMissionId(ROUTE, MISSION).orElseThrow().getContent().getRoute();
  }

  private static MissionRouteSearchRequest searchFor(UUID unit) {
    return searchFor(unit, null);
  }

  private static MissionRouteSearchRequest searchFor(UUID unit, @Nullable Set<UUID> pinned) {
    return new MissionRouteSearchRequest(
        List.of(new MissionFleetEntry(unit, null, 0, null)), ROUTE, pinned);
  }

  private void readAs(boolean seesEquipment) {
    when(missions.readable(MISSION))
        .thenReturn(new RouteMission(MISSION, "Haul", null, 0, false, false, seesEquipment));
  }

  private void manage() {
    when(missions.manageable(MISSION))
        .thenReturn(new RouteMission(MISSION, "Haul", null, 0, false, true, true));
  }

  private StoredRoute opened() {
    ArgumentCaptor<StoredRoute> stored = ArgumentCaptor.captor();
    verify(reopening).reopen(stored.capture(), eq(CALLER), any(RouteEcho.class));
    return stored.getValue();
  }

  private RouteEcho echo() {
    ArgumentCaptor<RouteEcho> echo = ArgumentCaptor.captor();
    verify(reopening).reopen(any(StoredRoute.class), eq(CALLER), echo.capture());
    return echo.getValue();
  }

  private static RouteShipValues hold(RouteShipDrive drive) {
    return new RouteShipValues(74, List.of(1, 8), false, drive);
  }

  private static FleetShip ship(
      String name, UUID hangarShip, RouteShipDrive drive, FleetObstacle obstacle) {
    return new FleetShip(
        new RouteUnit(
            UUID.randomUUID(), name, SHIP_TYPE, hangarShip, null, hangarShip != null, false, false),
        "Hauler",
        null,
        hangarShip,
        hangarShip == null ? null : hold(drive),
        74,
        obstacle);
  }
}
