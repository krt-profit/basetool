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

import de.greluc.krt.profit.basetool.backend.loadout.api.FreightGrid;
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutReach;
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutSight;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteMission;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteUnit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberHoldings;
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
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ShipGrids;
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
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteSearches;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteTask;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;

/** What a mission route's jobs compute with and tell whom (REQ-TRADE-100 to REQ-TRADE-105). */
class MissionRouteJobsTest {

  private static final UUID MISSION = UUID.randomUUID();
  private static final UUID ROUTE = UUID.randomUUID();
  private static final UUID SHIP_TYPE = UUID.randomUUID();
  private static final UUID HANGAR_SHIP = UUID.randomUUID();
  private static final UUID OWN_SHIP = UUID.randomUUID();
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
    readAs(LoadoutReach.MISSION);

    jobs.open(CALLER, MISSION, ROUTE);

    assertThat(echo()).isEqualTo(RouteEcho.FULL);
    RouteRequest asked = opened().content().getRequest();
    assertThat(asked.stopTimes()).isEqualTo(TIMES);
    assertThat(asked.ships()).containsExactly(alpha.entry(7_000L, 2, null));
  }

  @Test
  void aReaderOutsideTheCircleGetsACheckThatNamesNoLoadoutDrive() {
    readAs(LoadoutReach.OWN);

    jobs.open(CALLER, MISSION, ROUTE);

    assertThat(echo()).isEqualTo(new RouteEcho(RouteJobKind.CHECK, new ConcealedDrives(Set.of(0))));
    assertThat(opened().content().getShips().getFirst().values().drive()).isNull();
  }

  @Test
  void aCopyForAReaderOutsideTheCircleFliesTheTypesDriveAndKeepsTheHold() {
    readAs(LoadoutReach.OWN);

    jobs.copy(CALLER, MISSION, ROUTE);

    assertThat(echo()).isEqualTo(RouteEcho.FULL);
    RouteShipEntry copied = opened().content().getRequest().ships().getFirst();
    assertThat(copied.hangarShipId()).isNull();
    assertThat(copied.values()).isEqualTo(hold(RouteShipDrive.of(FACTORY)));
    assertThat(opened().content().getShips().getFirst().values().drive()).isNull();
  }

  @Test
  void anOwnerOutsideTheCircleOpensTheRouteWithTheDriveOfTheirOwnShip() {
    readAs(LoadoutReach.OWN, OWN_SHIP);
    flyWithAnOwnShip();

    jobs.open(CALLER, MISSION, ROUTE);

    assertThat(echo()).isEqualTo(new RouteEcho(RouteJobKind.CHECK, new ConcealedDrives(Set.of(0))));
    assertThat(opened().content().getShips())
        .extracting(ship -> ship.values().drive())
        .containsExactly(null, CRAFTED);
  }

  @Test
  void aCopyForAnOwnerOutsideTheCircleKeepsTheDriveOfTheirOwnShip() {
    readAs(LoadoutReach.OWN, OWN_SHIP);
    flyWithAnOwnShip();

    jobs.copy(CALLER, MISSION, ROUTE);

    assertThat(opened().content().getRequest().ships())
        .extracting(RouteShipEntry::values)
        .containsExactly(hold(RouteShipDrive.of(FACTORY)), hold(CRAFTED));
    assertThat(opened().content().getShips())
        .extracting(ship -> ship.values().drive())
        .containsExactly(null, CRAFTED);
  }

  @Test
  void aRouteWithoutAFleetTellsAnOutsiderNothingOfTheDriveBehindAChosenOne() {
    readAs(LoadoutReach.OWN);
    UUID chosen = flyAChosenDriveWithoutAFleet();

    jobs.open(CALLER, MISSION, ROUTE);

    assertThat(echo().concealed()).isEqualTo(ConcealedDrives.NONE);
    assertThat(opened().content().getRequest().ships())
        .containsExactly(alpha.entry(null, 0, chosen).withValues(hold(null)));
  }

  @Test
  void aCopyOfARouteWithoutAFleetFliesTheChosenDriveAndNamesNoOther() {
    readAs(LoadoutReach.OWN);
    UUID chosen = flyAChosenDriveWithoutAFleet();

    jobs.copy(CALLER, MISSION, ROUTE);

    assertThat(opened().content().getRequest().ships())
        .containsExactly(alpha.entry(null, 0, chosen).withValues(hold(null)));
  }

  @Test
  void aFleetThatLostItsShipsIsComputedWithTheStoredOnes() {
    readAs(LoadoutReach.OWN);
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of(bravo)));

    jobs.open(CALLER, MISSION, ROUTE);

    assertThat(opened().content().getRequest().ships())
        .containsExactly(alpha.entry(7_000L, 2, null));
    assertThat(echo().concealed().entries()).containsExactly(0);
  }

  @Test
  void theCircleHearsNothingOfALoadoutWhoseOwnerLeftTheRoster() {
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of(FleetShips.offRoster(alpha))));
    readAs(LoadoutReach.MISSION);

    jobs.open(CALLER, MISSION, ROUTE);

    assertThat(opened().content().getShips().getFirst().values().drive()).isNull();
    assertThat(opened().content().getRequest().ships().getFirst().values()).isNull();
  }

  @ParameterizedTest
  @EnumSource
  void aShipNoUnitCarriesAnyMoreTellsOnlyAnAdminItsDrive(LoadoutReach reach) {
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of(escort)));
    readAs(reach);
    boolean isTold = reach == LoadoutReach.EVERY;

    jobs.open(CALLER, MISSION, ROUTE);

    assertThat(echo())
        .isEqualTo(
            isTold
                ? RouteEcho.FULL
                : new RouteEcho(RouteJobKind.CHECK, new ConcealedDrives(Set.of(0))));
    assertThat(opened().content().getShips().getFirst().values().drive())
        .isEqualTo(isTold ? CRAFTED : null);
  }

  @Test
  void aCopyForTheCircleFliesTheTypesDriveOnceNoUnitCarriesTheShip() {
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of(escort)));
    readAs(LoadoutReach.MISSION);

    jobs.copy(CALLER, MISSION, ROUTE);

    assertThat(opened().content().getRequest().ships().getFirst().values())
        .isEqualTo(hold(RouteShipDrive.of(FACTORY)));
    assertThat(opened().content().getShips().getFirst().values().drive()).isNull();
  }

  @Test
  void anOwnerKeepsTheDriveOfTheirShipAndLearnsNoneOfTheOneTheUnitGotSince() {
    FleetShip swapped = ship("Alpha", UUID.randomUUID(), CRAFTED, null);
    MissionRoute route = routes.findByIdAndMissionId(ROUTE, MISSION).orElseThrow();
    route.store(
        route.getContent(),
        List.of(new FleetMember(swapped.unit().id(), "Alpha", HANGAR_SHIP, true, 7_000L, 2, null)),
        Instant.EPOCH);
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of(swapped)));
    readAs(LoadoutReach.OWN, HANGAR_SHIP);

    jobs.open(CALLER, MISSION, ROUTE);

    assertThat(opened().content().getShips().getFirst().values().drive()).isEqualTo(CRAFTED);
    assertThat(echo().concealed().entries()).containsExactly(0);
  }

  @Test
  void aPlanStoredForAnotherShipTellsItsOwnerNothingOfTheOneItWasComputedWith() {
    FleetShip swapped =
        new FleetShip(
            new RouteUnit(alpha.unit().id(), "Alpha", SHIP_TYPE, OWN_SHIP, null, false),
            "Hauler",
            null,
            OWN_SHIP,
            hold(RouteShipDrive.of(FACTORY)),
            74,
            null);
    RouteShipDrive chosen = RouteShipDrive.of(TestDrives.known(TestDrives.HURACAN));
    RouteShipEntry entry = alpha.entry(7_000L, 2, UUID.randomUUID());
    FleetPlan plan =
        FleetPlan.of(
            new JobRoute(
                RouteJobKind.REPLAN,
                true,
                RouteWorld.request(3, false).withShips(List.of(entry)).withStopTimes(TIMES),
                List.of(new RouteJobShip(SHIP_TYPE, null, 72, hold(chosen), null)),
                new RandomRoutes().route(),
                "before",
                MemberHoldings.NONE),
            List.of(alpha.unit().id()),
            new FleetBoard(List.of(swapped)));
    routes
        .findByIdAndMissionId(ROUTE, MISSION)
        .orElseThrow()
        .store(plan.content(), plan.fleet(), Instant.EPOCH);
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of()));
    when(missions.readable(MISSION))
        .thenReturn(
            new RouteMission(
                MISSION, "Haul", null, 0, true, false, sight(LoadoutReach.OWN, OWN_SHIP)));

    jobs.copy(CALLER, MISSION, ROUTE);

    assertThat(opened().content().getRequest().ships())
        .containsExactly(entry.withValues(hold(null)));
    assertThat(opened().content().getShips().getFirst().values().drive()).isEqualTo(chosen);
  }

  @Test
  void anOwnersCopyOutOfAMissionThatIsOverKeepsTheDriveOfTheirShip() {
    when(missions.readable(MISSION))
        .thenReturn(
            new RouteMission(
                MISSION, "Haul", null, 0, true, false, sight(LoadoutReach.OWN, HANGAR_SHIP)));
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of()));

    jobs.copy(CALLER, MISSION, ROUTE);

    assertThat(opened().content().getRequest().ships().getFirst().values())
        .isEqualTo(hold(CRAFTED));
    assertThat(opened().content().getShips().getFirst().values().drive()).isEqualTo(CRAFTED);
  }

  @Test
  void nothingIsComputedForAMissionThatIsOver() {
    RouteMission over =
        new RouteMission(MISSION, "Haul", null, 0, true, true, sight(LoadoutReach.EVERY));
    when(missions.readable(MISSION)).thenReturn(over);
    when(missions.manageable(MISSION)).thenReturn(over);

    assertOver(() -> jobs.open(CALLER, MISSION, ROUTE));
    assertOver(() -> jobs.plan(CALLER, MISSION, ROUTE, new MissionRoutePlanRequest(null, null)));
    assertOver(() -> jobs.search(CALLER, MISSION, searchFor(bravo.unit().id())));
    verifyNoInteractions(reopening, searches, edits);
  }

  @ParameterizedTest
  @EnumSource
  void aCopyOutOfAMissionThatIsOverFliesTheShipsOfThePlan(LoadoutReach reach) {
    when(missions.readable(MISSION))
        .thenReturn(new RouteMission(MISSION, "Haul", null, 0, true, false, sight(reach)));
    FleetShip swapped =
        new FleetShip(
            new RouteUnit(alpha.unit().id(), "Alpha", UUID.randomUUID(), null, null, false),
            "Other",
            null,
            null,
            null,
            12,
            null);
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of(swapped)));

    jobs.copy(CALLER, MISSION, ROUTE);

    assertThat(opened().content().getRequest().ships())
        .containsExactly(
            alpha
                .entry(7_000L, 2, null)
                .withValues(
                    hold(reach == LoadoutReach.EVERY ? CRAFTED : RouteShipDrive.of(FACTORY))));
    assertThat(opened().content().getShips().getFirst().values().drive())
        .isEqualTo(reach == LoadoutReach.EVERY ? CRAFTED : null);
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
    verify(searches, never()).search(any(), any(), any());
  }

  @Test
  void onlyTheCircleHearsThatALoadoutLeavesNoRoom() {
    FleetShip bomber = ship("Bomber", HANGAR_SHIP, CRAFTED, FleetObstacle.NO_CARGO_IN_LOADOUT);
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of(bomber)));

    manage(LoadoutReach.MISSION);
    assertThatThrownBy(() -> jobs.search(CALLER, MISSION, searchFor(bomber.unit().id())))
        .isInstanceOf(TradeRouteProblemException.class)
        .hasMessage("error.traderoute.ship.noCargoInLoadout");

    manage(LoadoutReach.OWN);
    MissionRoutePlanRequest asked =
        new MissionRoutePlanRequest(
            List.of(new MissionFleetEntry(bomber.unit().id(), null, 0, null)), null);
    assertThatThrownBy(() -> jobs.search(CALLER, MISSION, searchFor(bomber.unit().id())))
        .isInstanceOf(TradeRouteProblemException.class)
        .hasMessage("error.traderoute.ship.noCargo");
    assertThatThrownBy(() -> jobs.plan(CALLER, MISSION, ROUTE, asked))
        .isInstanceOf(TradeRouteProblemException.class)
        .hasMessage("error.traderoute.ship.noCargo");
  }

  @Test
  void onlyTheCurrentVisibleLoadoutContributesItsGridsToAPlan() {
    ShipGrids layout = new ShipGrids(false, false, List.of(new FreightGrid(74, List.of(1.0, 8.0))));
    var ship =
        new FleetShip(
            alpha.unit(),
            alpha.typeName(),
            alpha.typeNameDe(),
            alpha.hangarShipId(),
            alpha.values(),
            alpha.scu(),
            null,
            layout);
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of(ship)));
    manage();
    jobs.search(CALLER, MISSION, searchFor(ship.unit().id()));
    verify(searches).search(any(), eq(CALLER), eq(Map.of(0, layout)));
    readAs(LoadoutReach.MISSION);
    jobs.open(CALLER, MISSION, ROUTE);
    assertThat(echo().grids()).containsOnlyKeys(0).containsEntry(0, layout);

    manage(LoadoutReach.OWN);
    jobs.search(CALLER, MISSION, searchFor(ship.unit().id()));
    verify(searches).search(any(), eq(CALLER), eq(Map.of()));
  }

  @Test
  void aFleetSearchTakesTheRoutesRequestWithTheFleetAsShips() {
    manage();

    jobs.search(CALLER, MISSION, searchFor(bravo.unit().id()));

    ArgumentCaptor<RouteRequest> asked = ArgumentCaptor.captor();
    verify(searches).search(asked.capture(), eq(CALLER), eq(Map.of()));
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
    when(searches.search(any(), any(), any()))
        .thenAnswer(
            call -> real.search(call.getArgument(0), call.getArgument(1), call.getArgument(2)));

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
    verify(edits).optimise(asked.capture(), eq(plan), eq(pinned), eq(CALLER), eq(Map.of()));
    assertThat(asked.getValue().ships()).containsExactly(bravo.entry(null, 0, null));
    verify(searches, never()).search(any(), any(), any());
  }

  @Test
  void aPinnedTerminalThatIsNoStopOfTheRouteIsRefused() {
    manage();
    UUID elsewhere = UUID.randomUUID();

    assertThatThrownBy(
            () -> jobs.search(CALLER, MISSION, searchFor(bravo.unit().id(), Set.of(elsewhere))))
        .isInstanceOf(TradeRouteProblemException.class)
        .hasMessage("error.traderoute.unknown.terminal");
    verify(edits, never()).optimise(any(), any(), any(), any(), any());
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

  private static void assertOver(ThrowingCallable refused) {
    assertThatThrownBy(refused)
        .isInstanceOf(TradeRouteProblemException.class)
        .hasMessage("error.traderoute.mission.finished");
  }

  /** Stores a fleet of another member's ship and one of the caller's. */
  private void flyWithAnOwnShip() {
    FleetShip own = ship("Own", OWN_SHIP, CRAFTED, null);
    List<RouteShipEntry> entries = List.of(alpha.entry(null, 0, null), own.entry(null, 0, null));
    RouteJobShip planned = new RouteJobShip(SHIP_TYPE, null, 74, hold(CRAFTED), null);
    MissionRoute route = routes.findByIdAndMissionId(ROUTE, MISSION).orElseThrow();
    RouteContent plan = route.getContent();
    route.store(
        new RouteContent(
            plan.getRequest().withShips(entries),
            List.of(planned, planned),
            plan.getRoute(),
            "before"),
        List.of(alpha.member(entries.getFirst()), own.member(entries.getLast())),
        Instant.EPOCH);
    when(fleets.read(MISSION)).thenReturn(new FleetBoard(List.of(alpha, own)));
    when(drives.effectiveOf(any())).thenReturn(List.of(FACTORY, FACTORY));
  }

  /** Stores another member's ship with a drive the manager chose, and no fleet. */
  private UUID flyAChosenDriveWithoutAFleet() {
    UUID chosen = UUID.randomUUID();
    MissionRoute route = routes.findByIdAndMissionId(ROUTE, MISSION).orElseThrow();
    RouteContent plan = route.getContent();
    route.store(
        new RouteContent(
            plan.getRequest().withShips(List.of(alpha.entry(null, 0, chosen))),
            List.of(new RouteJobShip(SHIP_TYPE, null, 74, hold(RouteShipDrive.of(FACTORY)), null)),
            plan.getRoute(),
            "before"),
        List.of(),
        Instant.EPOCH);
    return chosen;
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

  private void readAs(LoadoutReach reach, UUID... own) {
    when(missions.readable(MISSION))
        .thenReturn(new RouteMission(MISSION, "Haul", null, 0, false, false, sight(reach, own)));
  }

  private void manage() {
    manage(LoadoutReach.MISSION);
  }

  private void manage(LoadoutReach reach) {
    when(missions.manageable(MISSION))
        .thenReturn(new RouteMission(MISSION, "Haul", null, 0, false, true, sight(reach)));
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

  private static LoadoutSight sight(LoadoutReach reach, UUID... own) {
    return new LoadoutSight(reach, Set.of(own));
  }

  private static RouteShipValues hold(RouteShipDrive drive) {
    return new RouteShipValues(74, List.of(1, 8), false, drive);
  }

  private static FleetShip ship(
      String name, UUID hangarShip, RouteShipDrive drive, FleetObstacle obstacle) {
    return new FleetShip(
        new RouteUnit(UUID.randomUUID(), name, SHIP_TYPE, hangarShip, null, false),
        "Hauler",
        null,
        hangarShip,
        hangarShip == null ? null : hold(drive),
        74,
        obstacle);
  }
}
