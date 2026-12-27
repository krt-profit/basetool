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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import static de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.EditDesk.OWNER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberHoldings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDeviations;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteShipDeviation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStopDeviation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.UnknownRouteReference;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ConcealedDrives;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteComputation;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteShipResolver;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.deviation.RouteDeviations;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobBudget;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteTask;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteWork;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.AvoidedConnection;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.RouteAvoidances;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** What opening a stored route computes, compares and stores (REQ-TRADE-084 to REQ-TRADE-086). */
class RouteReopeningTest {

  private static final UUID HANGAR_SHIP = UUID.randomUUID();
  private static final UUID SHIP_TYPE = UUID.randomUUID();
  private static final UUID DRIVE = UUID.randomUUID();

  private final TradeRouteProperties properties =
      BoundProperties.defaults(TradeRouteProperties.class);
  private final JobBudget budget = mock(JobBudget.class);
  private final List<RouteTask> tasks = new ArrayList<>();
  private final List<RouteContent> refreshed = new ArrayList<>();
  private boolean stopping;
  private StoredRoute stored;
  private Consumer<MemberHoldings> admission = _ -> {};

  @BeforeEach
  void setUp() {
    RouteWorld before = market(150);
    RouteJob job = new EditDesk(before).plan(RouteWorld.request(3, false), "A", "B", "C");
    RouteJobShip ship =
        new RouteJobShip(
            SHIP_TYPE, HANGAR_SHIP, 100, new RouteShipValues(104, List.of(), false, null), null);
    stored =
        new StoredRoute(
            UUID.randomUUID(),
            7,
            new RouteContent(
                job.request().withShips(List.of(flying(HANGAR_SHIP))),
                List.of(ship),
                EditDesk.routeOf(job),
                "before"));
  }

  @Test
  void openingStartsOneJobOnTheStoredStopsAndComparesWithTheStoredRoute() {
    ReopenedRoute opened = open(market(180), true);

    assertThat(tasks).singleElement().returns(RouteJobKind.REPLAN, RouteTask::kind);
    assertThat(opened.state()).isEqualTo(ReopenedRoute.State.COMPUTABLE);
    assertThat(names(EditDesk.routeOf(opened.job()))).containsExactly("A", "B", "C");
    TradeRouteDeviations found = deviationsOf(opened);
    assertThat(found.computable()).isTrue();
    assertThat(found.profit().before()).isEqualByComparingTo("15000");
    assertThat(found.profit().now()).isEqualByComparingTo("18000");
    assertThat(found.stops())
        .singleElement()
        .satisfies(stop -> {
          assertThat(stop.stop()).isEqualTo(1);
          assertThat(stop.trades())
              .singleElement()
              .satisfies(trade -> assertThat(trade.priceHighlighted()).isTrue());
        });
  }

  @Test
  void aSecondOpeningComparesWithTheResultOfTheFirst() {
    open(market(180), true);
    RouteContent today = refreshed.getFirst();
    stored = new StoredRoute(stored.id(), stored.contentVersion(), today);

    TradeRouteDeviations found = deviationsOf(open(market(180), true));

    assertThat(found.profit().before()).isEqualByComparingTo("18000");
    assertThat(found.profit().difference()).isEqualByComparingTo("0");
    assertThat(found.stops()).isEmpty();
  }

  @Test
  void aHangarShipThatIsGoneIsComputedAsItsTypeAndTheStoredRequestKeepsIt() {
    ReopenedRoute opened = open(market(150), false);

    assertThat(opened.state()).isEqualTo(ReopenedRoute.State.SHIP_AS_TYPE);
    assertThat(opened.job().request().ships())
        .containsExactly(new RouteShipEntry(SHIP_TYPE, null, null, DRIVE, 4, 90_000L, null, null));
    assertThat(deviationsOf(opened).ships())
        .singleElement()
        .satisfies(ship ->
            assertThat(ship.kinds())
                .containsExactly(TradeRouteShipDeviation.Kind.HANGAR_SHIP_GONE));
    assertThat(refreshed)
        .singleElement()
        .extracting(RouteContent::getRequest)
        .isEqualTo(stored.content().getRequest());
  }

  @Test
  void aMissingTerminalLeavesTheStoredRoute() {
    RouteWorld today =
        world("A", "C").sells("A", "ore", 100).buys("C", "ore", 10).buys("C", "gas", 300);

    ReopenedRoute opened = open(today, true);

    assertThat(opened.state()).isEqualTo(ReopenedRoute.State.NOT_COMPUTABLE);
    TradeRouteResult result = Objects.requireNonNull(opened.job().result());
    assertThat(result.routes()).containsExactly(stored.content().getRoute());
    assertThat(result.dataVersion()).isEqualTo("before");
    assertThat(result.refusal()).isEqualTo(TradeRouteProblemCode.TRADE_ROUTE_UNKNOWN_REFERENCE);
    assertThat(result.unknownReference())
        .isEqualTo(new UnknownRouteReference("/edit/stops", RouteWorld.id("B")));
    assertThat(deviationsOf(opened).computable()).isFalse();
    assertThat(deviationsOf(opened).stops())
        .filteredOn(stop -> stop.obstacle() != null)
        .singleElement()
        .returns(1, TradeRouteStopDeviation::stop)
        .returns(TradeRouteStopDeviation.Obstacle.TERMINAL_GONE, TradeRouteStopDeviation::obstacle);
    assertThat(refreshed).isEmpty();
  }

  @Test
  void aCopyThatCannotBeComputedNamesNoReasonOfALoadout() {
    RouteContent own = stored.content();
    RouteShipDrive guessed =
        new RouteShipDrive(
            null,
            DriveSource.FACTORY,
            false,
            Set.of(DriveEstimate.EMPTY_LOADOUT_SLOT),
            TestDrives.TS_2,
            null);
    RouteJobShip ship =
        new RouteJobShip(
            SHIP_TYPE, HANGAR_SHIP, 100, new RouteShipValues(104, List.of(), true, guessed), null);
    stored =
        new StoredRoute(
            stored.id(),
            7,
            new RouteContent(own.getRequest(), List.of(ship), own.getRoute(), "before")
                .withoutMemberShips());

    RouteJob told = open(world("A", "C").sells("A", "ore", 100), true).job();

    assertThat(Objects.requireNonNull(told.result()).refusal()).isNotNull();
    assertThat(told.ships())
        .singleElement()
        .satisfies(answered -> {
          assertThat(answered.values().scuEstimated()).isTrue();
          assertThat(Objects.requireNonNull(answered.values().drive()).estimates())
              .containsExactly(DriveEstimate.FACTORY_DRIVE_ASSUMED);
        });
    assertThat(told.request().ships())
        .extracting(entry -> Objects.requireNonNull(entry.values()))
        .containsExactly(told.ships().getFirst().values());
  }

  @Test
  void aRouteThatCannotBeComputedShowsTodaysRatings() {
    RouteWorld today = world("A", "C").bugs(RouteWorld.id("A"), 4);

    TradeRoute shown = EditDesk.routeOf(open(today, true).job());

    assertThat(shown.stops().getFirst().bugs())
        .isNotNull()
        .returns(BigDecimal.valueOf(4), RatingAggregate::value);
    assertThat(shown).isNotEqualTo(stored.content().getRoute());
  }

  @Test
  void aShipWithoutRoomLeavesTheStoredRoute() {
    RouteWorld today = market(150);
    RouteShipResolver fleet = RouteWorld.fleetWithoutRoom(HANGAR_SHIP);

    ReopenedRoute opened = open(today, fleet);

    assertThat(opened.state()).isEqualTo(ReopenedRoute.State.NOT_COMPUTABLE);
    assertThat(EditDesk.routeOf(opened.job())).isEqualTo(stored.content().getRoute());
    assertThat(deviationsOf(opened).ships())
        .singleElement()
        .satisfies(ship ->
            assertThat(ship.kinds()).containsExactly(TradeRouteShipDeviation.Kind.NO_CARGO_SPACE));
    assertThat(refreshed).isEmpty();
  }

  @ParameterizedTest
  @EnumSource(
      value = TradeRouteProblemCode.class,
      names = {
        "TRADE_ROUTE_SHIP_NOT_OFFERED",
        "TRADE_ROUTE_SHIP_NO_QUANTUM_DRIVE",
        "TRADE_ROUTE_SHIP_DRIVE_NOT_OFFERED",
        "TRADE_ROUTE_SHIP_DRIVE_NOT_FITTING",
        "TRADE_ROUTE_SHIP_CARGO_UNKNOWN",
        "TRADE_ROUTE_SHIP_NO_CARGO",
        "TRADE_ROUTE_SHIP_RESERVE_ABOVE_CAPACITY"
      })
  void aShipThatCannotFlyAnyMoreIsNamedWithTheReason(TradeRouteProblemCode code) {
    RouteShipResolver fleet = mock(RouteShipResolver.class);
    when(fleet.ownedShips(any(), any())).thenReturn(Set.of(HANGAR_SHIP));
    when(fleet.resolve(any(), any(), any()))
        .thenThrow(TradeRouteProblemException.ship(code, "refused", 0));

    ReopenedRoute opened = open(market(150), fleet);

    assertThat(opened.state()).isEqualTo(ReopenedRoute.State.NOT_COMPUTABLE);
    assertThat(Objects.requireNonNull(opened.job().result()).refusal()).isEqualTo(code);
    assertThat(deviationsOf(opened).ships())
        .singleElement()
        .returns(Set.of(TradeRouteShipDeviation.Kind.NOT_USABLE), TradeRouteShipDeviation::kinds);
  }

  @Test
  void aChosenDriveThatIsGoneIsNamedWithItsId() {
    UnknownRouteReference drive = new UnknownRouteReference("/ships/0/quantumDriveId", DRIVE);
    RouteShipResolver fleet = mock(RouteShipResolver.class);
    when(fleet.ownedShips(any(), any())).thenReturn(Set.of(HANGAR_SHIP));
    when(fleet.resolve(any(), any(), any()))
        .thenThrow(
            TradeRouteProblemException.unknownReference("gone", drive.pointer(), drive.id()));

    ReopenedRoute opened = open(market(150), fleet);

    assertThat(Objects.requireNonNull(opened.job().result()))
        .returns(TradeRouteProblemCode.TRADE_ROUTE_UNKNOWN_REFERENCE, TradeRouteResult::refusal)
        .returns(drive, TradeRouteResult::unknownReference);
  }

  @Test
  void anUnknownDriveUnderATimedObjectiveIsNamed() {
    RouteContent content = stored.content();
    stored =
        new StoredRoute(
            stored.id(),
            7,
            new RouteContent(
                content.getRequest().withObjective(RouteObjective.PROFIT_PER_HOUR),
                content.getShips(),
                content.getRoute(),
                "before"));
    RouteWorld today = market(150).withoutDrives();

    ReopenedRoute opened = open(today, true);

    assertThat(Objects.requireNonNull(opened.job().result()).refusal())
        .isEqualTo(TradeRouteProblemCode.TRADE_ROUTE_DRIVE_UNKNOWN);
  }

  @Test
  void onlyTheEntryOfTheLostHangarShipStandsIn() {
    RouteShipResolver fleet = fleet(market(150), false);

    open(market(150), fleet);

    verify(fleet).resolve(any(), any(), eq(Set.of(0)));
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aConcealedLoadoutIsLeftOutOfTheAnswerAndCountsInTheFigures(boolean driveChosen) {
    RouteWorld today = market(150);
    RouteContent content = stored.content();
    RouteShipValues values =
        new RouteShipValues(
            100, List.of(), false, RouteShipDrive.of(TestDrives.known(TestDrives.TS_2)));
    stored =
        new StoredRoute(
            stored.id(),
            7,
            new RouteContent(
                content
                    .getRequest()
                    .withShips(
                        List.of(
                            new RouteShipEntry(
                                SHIP_TYPE,
                                null,
                                null,
                                driveChosen ? DRIVE : null,
                                0,
                                null,
                                null,
                                values))),
                content.getShips(),
                content.getRoute(),
                "before"));
    RouteJob full = reopening(today, today.fleet()).reopen(stored, OWNER, RouteEcho.FULL).job();

    RouteJob told =
        reopening(today, today.fleet())
            .reopen(
                stored, OWNER, new RouteEcho(RouteJobKind.CHECK, new ConcealedDrives(Set.of(0))))
            .job();

    assertThat(full.ships()).allSatisfy(ship -> assertThat(ship.values().drive()).isNotNull());
    assertThat(told.kind()).isEqualTo(RouteJobKind.CHECK);
    assertThat(told.request().ships())
        .extracting(ship -> Objects.requireNonNull(ship.values()).drive())
        .containsOnlyNulls();
    assertThat(told.ships())
        .allSatisfy(ship -> assertThat(ship.values().drive() != null).isEqualTo(driveChosen));
    assertThat(EditDesk.routeOf(told)).isEqualTo(EditDesk.routeOf(full));
  }

  @Test
  void aStoredPlanIsShownAsItsReaderGotItWhateverTodaysFleetConceals() {
    RouteWorld today = world("A", "C").sells("A", "ore", 100);
    RouteContent content = stored.content();
    RouteShipValues values =
        new RouteShipValues(
            100, List.of(), false, RouteShipDrive.of(TestDrives.known(TestDrives.TS_2)));
    RouteJobShip own = new RouteJobShip(SHIP_TYPE, null, 100, values, null);
    RouteJobShip another = own.withoutDrive();
    RouteShipEntry left = new RouteShipEntry(SHIP_TYPE, null, null, null, 0, null, null, values);
    stored =
        new StoredRoute(
            stored.id(),
            7,
            new RouteContent(
                content.getRequest().withShips(List.of(left)),
                List.of(own, another),
                content.getRoute(),
                "before"));

    RouteJob told =
        reopening(today, today.fleet())
            .reopen(
                stored, OWNER, new RouteEcho(RouteJobKind.CHECK, new ConcealedDrives(Set.of(0))))
            .job();

    assertThat(Objects.requireNonNull(told.result()).refusal()).isNotNull();
    assertThat(told.ships()).containsExactly(own, another);
    assertThat(told.request().ships()).containsExactly(left.withoutOwnDrive());
  }

  @Test
  void anAvoidanceThatIsGoneIsCountedAndTheStoredRequestKeepsIt() {
    RouteContent content = stored.content();
    RouteRequest avoiding =
        content
            .getRequest()
            .withAvoided(
                new RouteAvoidances(
                    Set.of(new AvoidedConnection(UUID.randomUUID(), UUID.randomUUID())), Set.of()));
    stored =
        new StoredRoute(
            stored.id(),
            7,
            new RouteContent(avoiding, content.getShips(), content.getRoute(), "before"));

    ReopenedRoute opened = open(market(150), true);

    assertThat(opened.job().vanished()).isEqualTo(1);
    assertThat(refreshed).singleElement().extracting(RouteContent::getRequest).isEqualTo(avoiding);
  }

  @Test
  void aStoppedComputationStoresNothing() {
    stopping = true;

    open(market(180), true);

    assertThat(refreshed).isEmpty();
  }

  @Test
  void twoRoutesOfEqualContentAreComputedEachForItself() {
    open(market(180), true);
    stored = new StoredRoute(UUID.randomUUID(), stored.contentVersion(), stored.content());
    open(market(180), true);
    stored = new StoredRoute(stored.id(), stored.contentVersion() + 1, stored.content());
    open(market(180), true);

    assertThat(tasks).extracting(RouteTask::fingerprint).doesNotHaveDuplicates();
  }

  @Test
  void anOpeningThatRefreshesTheSnapshotSharesNoComputationThatDoesNot() {
    RouteWorld today = market(180);
    reopening(today, fleet(today, true)).reopen(stored, OWNER, admission, null);

    open(today, true);

    assertThat(tasks).extracting(RouteTask::fingerprint).doesNotHaveDuplicates();
    assertThat(refreshed).hasSize(1);
  }

  @Test
  void aRefusedOpeningStartsNothing() {
    IllegalStateException refusal = new IllegalStateException("not for this client");
    admission =
        _ -> {
          throw refusal;
        };

    for (RouteWorld today : List.of(market(150), world("A", "B"))) {
      assertThatThrownBy(() -> open(today, true)).isSameAs(refusal);
    }

    assertThat(tasks).isEmpty();
    assertThat(refreshed).isEmpty();
  }

  @Test
  void aRouteComputedWithOtherShipsStillTellsTheHangarShipItIsComparedWith() {
    List<MemberHoldings> asked = new ArrayList<>();
    admission = asked::add;
    RouteContent other =
        new RouteContent(
            stored.content().getRequest().withShips(List.of(flying(null))),
            stored.content().withoutHangarShips().getShips(),
            stored.content().getRoute(),
            "before");
    stored = stored.computedAs(other);

    RouteJob job = open(market(150), true).job();

    assertThat(asked).containsExactly(new MemberHoldings(true, false));
    assertThat(job.holdings()).isEqualTo(new MemberHoldings(true, false));
  }

  @Test
  void withoutBudgetNothingStarts() {
    doThrow(
            new TradeRouteProblemException(
                TradeRouteProblemCode.TRADE_ROUTE_BUDGET_EXCEEDED, "budget"))
        .when(budget)
        .spend(any());

    assertThatThrownBy(() -> open(market(180), true))
        .isInstanceOf(TradeRouteProblemException.class);
    assertThat(tasks).isEmpty();
  }

  private ReopenedRoute open(RouteWorld today, boolean owned) {
    return open(today, fleet(today, owned));
  }

  private ReopenedRoute open(RouteWorld today, RouteShipResolver fleet) {
    return reopening(today, fleet).reopen(stored, OWNER, admission, refreshed::add);
  }

  private RouteReopening reopening(RouteWorld today, RouteShipResolver fleet) {
    RouteJobs jobs = mock(RouteJobs.class);
    when(jobs.start(any(), any())).thenAnswer(call -> run(call.getArgument(0)));
    RouteDescriber describer = new RouteDescriber(today);
    RouteDiffer differ = new RouteDiffer(market(1));
    Clock clock = Clock.fixed(RouteWorld.NOW, ZoneOffset.UTC);
    return new RouteReopening(
        budget,
        fleet,
        new EditPreparation(
            new JobRoutes(jobs), new FlightOnDesk(), today.resolver(properties, fleet), properties),
        new RouteEditComputation(
            new RouteComputation(properties),
            describer,
            differ,
            new StopChoices(describer, differ, today, clock)),
        new RouteDeviations(properties),
        today::data,
        jobs,
        clock);
  }

  private RouteJob run(RouteTask task) {
    tasks.add(task);
    RouteWork.Outcome outcome = task.work().run(_ -> {}, () -> stopping);
    return new RouteJob(
        UUID.randomUUID(),
        task.kind(),
        RouteJobStatus.COMPLETED,
        RouteWorld.NOW,
        RouteWorld.NOW,
        RouteWorld.NOW,
        60,
        task.request(),
        task.ships(),
        task.vanished(),
        0,
        0,
        outcome.result(),
        task.holdings(),
        false);
  }

  private static RouteShipResolver fleet(RouteWorld today, boolean owned) {
    RouteShipResolver fleet = today.fleet();
    when(fleet.ownedShips(any(), any())).thenReturn(owned ? Set.of(HANGAR_SHIP) : Set.of());
    return fleet;
  }

  /** Ore is bought at A and sold at B, gas is bought at B and sold at C. */
  private static RouteWorld market(long orePrice) {
    return world("A", "B", "C")
        .sells("A", "ore", 100)
        .buys("B", "ore", orePrice)
        .sells("B", "gas", 200)
        .buys("C", "gas", 300);
  }

  private static RouteWorld world(String... terminals) {
    return new RouteWorld().terminals(terminals).ship(100, null);
  }

  private static RouteShipEntry flying(UUID hangarShip) {
    return new RouteShipEntry(null, null, hangarShip, DRIVE, 4, 90_000L, null, null);
  }

  private static TradeRouteDeviations deviationsOf(ReopenedRoute opened) {
    return Objects.requireNonNull(Objects.requireNonNull(opened.job().result()).deviations());
  }

  private static Stream<String> names(TradeRoute route) {
    return route.stops().stream().map(TradeRouteStop::terminalName);
  }
}
