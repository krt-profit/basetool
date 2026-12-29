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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HeldRows;
import de.greluc.krt.profit.basetool.backend.traderoute.CommittedTradeMarket;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightDevice;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightLoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightMarksRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOutcome;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStartRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStepRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightTickRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteContentRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteLabel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteSummary;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.assertj.core.groups.Tuple;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The route a member flies on real market rows (REQ-TRADE-133 to REQ-TRADE-151). */
@SpringBootTest
class FlightsTest {

  @Autowired private ApplicationContext context;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private FlightStarting starting;
  @Autowired private FlightProgress progress;
  @Autowired private FlightChanges changes;
  @Autowired private FlightEnding ending;
  @Autowired private FlightHistory history;
  @Autowired private FlightCleanup cleanup;
  @Autowired private SavedRouteService saved;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private FlightWorld world;
  private UUID a;
  private UUID b;
  private UUID c;
  private UUID d;
  private UUID ore;
  private UUID gas;

  @BeforeEach
  void setUp() {
    world = new FlightWorld(context, committed);
    a = world.market.a;
    b = world.market.b;
    c = world.market.c;
    d = world.market.d;
    ore = world.market.ore;
    gas = world.market.gas;
  }

  @Test
  void aStartedFlightHasALoadingJobPerTradeAndStandsAtItsFirstStop() {
    MemberFlight flight = world.flying(a, c);

    assertThat(flight.step()).isZero();
    assertThat(flight.loadingJobs())
        .extracting(FlightLoadingJob::side, FlightLoadingJob::plannedScu)
        .containsExactly(tuple(TradeSide.PURCHASE, 100), tuple(TradeSide.SALE, 100));
    assertThat(flight.planned()).isEqualByComparingTo("7000");
    assertThat(flight.earned()).isEqualByComparingTo("0");
    assertThat(flight.pricesChanged()).isFalse();
    assertThat(changes.show(world.member())).isEqualTo(flight);
  }

  @Test
  void theSafetyMarginCountsOnlyForWhatIsStillToBeTraded() {
    MemberFlight flight = world.flying(world.request(null).withSafetyMarginPercent(10), a, c);

    assertThat(flight.planned()).isEqualByComparingTo("7000");
    assertThat(flight.cautiousPlanned()).isEqualByComparingTo("4300");
    assertThat(flight.route().cautious().profit()).isEqualByComparingTo("4300");

    FlightLoadingJob bought = job(flight, 0, ore, TradeSide.PURCHASE);
    MemberFlight asPlanned = world.tick(flight, bought);

    assertThat(asPlanned.planned()).isEqualByComparingTo("7000");
    assertThat(asPlanned.cautiousPlanned()).isEqualByComparingTo("5300");

    MemberFlight open = world.untick(asPlanned, job(asPlanned, 0, ore, TradeSide.PURCHASE));
    MemberFlight less = world.tick(open, job(open, 0, ore, TradeSide.PURCHASE), 60, "100");

    assertThat(less.planned()).isEqualByComparingTo("5400");
    assertThat(less.cautiousPlanned()).isEqualByComparingTo("3860");
    TradeRoute route = less.route();
    assertThat(route.profit()).isEqualByComparingTo("5400");
    assertThat(route.capital()).isEqualByComparingTo("8200");
    assertThat(route.cautious().profit()).isEqualByComparingTo("3860");
    assertThat(route.cautious().revenue()).isEqualByComparingTo("12060");
    assertThat(route.ships())
        .singleElement()
        .satisfies(ship -> assertThat(ship.cautious()).isEqualTo(route.cautious()))
        .satisfies(ship -> assertThat(ship.capital()).isEqualTo(route.capital()));
    assertThat(route.stops().getFirst().trades())
        .extracting(trade -> trade.cautiousPrice().stripTrailingZeros().toPlainString())
        .containsExactlyInAnyOrder("100", "55");
  }

  @Test
  void aSecondFlightNeedsTheNameOfTheFirst_whichEndsAsAbandoned() {
    MemberFlight first = world.flying(a, c);
    UUID job = world.planned(world.request(null), a, b).id();

    refuses(TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_RUNNING, () -> start(job, null));
    refuses(TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_RUNNING, () -> start(job, UUID.randomUUID()));
    MemberFlight second = start(job, first.id());

    assertThat(FlightWorld.terminals(second)).containsExactly(a, b);
    assertThat(history.list(world.member()))
        .singleElement()
        .returns(FlightOutcome.ABANDONED, line -> line.outcome());
  }

  @Test
  void theConvoyMovesStepByStep_andOnlyOffALegBack() {
    MemberFlight flight = world.flying(a, c);

    MemberFlight leg = step(flight, 0, 1);
    assertThat(step(flight, 0, 1).step()).isEqualTo(1);
    FlightLoadingJob bought = job(flight, 0, ore, TradeSide.PURCHASE);
    refuses(TradeRouteProblemCode.TRADE_ROUTE_POSITION_INVALID, () -> world.tick(leg, bought));
    assertThat(step(leg, 1, 0).step()).isZero();
    world.untick(
        world.tick(flight, bought), job(changes.show(world.member()), 0, ore, TradeSide.PURCHASE));
    MemberFlight arrived = world.on(leg, 0);
    arrived = step(arrived, 0, 1);
    arrived = step(arrived, 1, 2);

    assertThat(arrived.step()).isEqualTo(2);
    assertThat(arrived.routeCounter()).isEqualTo(flight.routeCounter());
    refuses(TradeRouteProblemCode.TRADE_ROUTE_POSITION_INVALID, () -> step(flight, 2, 1));
    refuses(TradeRouteProblemCode.TRADE_ROUTE_POSITION_INVALID, () -> step(flight, 2, 3));
    isStale(() -> step(flight, 0, 1));
  }

  @Test
  void leavingAStopHandsOnThePricesOtherThanPlanned() {
    MemberFlight flight = world.flying(a, c);
    MemberFlight cheaper = world.tick(flight, job(flight, 0, ore, TradeSide.PURCHASE), 60, "90.5");
    MemberFlight both = world.tick(cheaper, job(cheaper, 0, gas, TradeSide.PURCHASE));
    double counted = memberReports("counted");

    assertThat(memberPrices()).isEmpty();

    MemberFlight leg = world.on(both, 1);

    assertThat(memberPrices()).containsExactly(tuple(a, ore, "BUY", "90.5", "90.5"));
    assertThat(memberReports("counted")).isEqualTo(counted + 1);

    MemberFlight arrived = world.on(leg, 1);
    MemberFlight sold = world.tick(arrived, job(arrived, 1, ore, TradeSide.SALE), 60, "160");

    assertThat(memberPrices()).hasSize(1);
    assertThat(memberReports("counted")).isEqualTo(counted + 1);

    ending.finish(world.owner, sold.id(), sold.routeCounter());

    assertThat(memberPrices())
        .containsExactlyInAnyOrder(
            tuple(a, ore, "BUY", "90.5", "90.5"), tuple(c, ore, "SELL", "160", "160"));
    assertThat(memberReports("counted")).isEqualTo(counted + 2);
  }

  @Test
  void abandoningAtTheLastStopDoesNotContributeItsPrices() {
    MemberFlight flight = world.flying(a, c);
    MemberFlight bought = world.tick(flight, job(flight, 0, ore, TradeSide.PURCHASE));
    MemberFlight arrived = world.on(bought, 2);
    MemberFlight sold = world.tick(arrived, job(arrived, 1, ore, TradeSide.SALE), 100, "160");

    ending.abandon(world.owner, sold.id(), sold.routeCounter());

    assertThat(memberPrices()).isEmpty();
  }

  @Test
  void aPriceFarFromTheLastKnownOneIsCountedButNotHandedOn() {
    MemberFlight flight = world.flying(a, c);
    MemberFlight ticked = world.tick(flight, job(flight, 0, ore, TradeSide.PURCHASE), 100, "60");
    double leftOut = memberReports("out_of_bounds");

    world.on(ticked, 1);

    assertThat(memberPrices()).isEmpty();
    assertThat(memberReports("out_of_bounds")).isEqualTo(leftOut + 1);
  }

  @Test
  void aTickAsPlannedKeepsThePlan() {
    MemberFlight flight = world.flying(a, c);
    FlightLoadingJob bought = job(flight, 0, ore, TradeSide.PURCHASE);

    MemberFlight ticked = world.tick(flight, bought);

    assertThat(job(ticked, 0, ore, TradeSide.PURCHASE))
        .returns(100, FlightLoadingJob::actualScu)
        .returns(bought.version() + 1, FlightLoadingJob::version);
    assertThat(ticked.routeCounter()).isEqualTo(flight.routeCounter());
    assertThat(ticked.change()).isNull();
    assertThat(ticked.aboardValue()).isEqualByComparingTo("10000");
    assertThat(ticked.shipStates().getFirst().aboard())
        .singleElement()
        .returns(100, cargo -> cargo.scu());
    MemberFlight again = world.tick(ticked, job(ticked, 0, ore, TradeSide.PURCHASE));
    assertThat(again).isEqualTo(ticked);
    isStale(() -> world.untick(flight, bought));
  }

  @Test
  void anotherQuantityPlansTheRestAnew_andUntickingTakesThatBack() {
    MemberFlight flight = world.flying(a, c);

    MemberFlight ticked = world.tick(flight, job(flight, 0, ore, TradeSide.PURCHASE), 60, "100");

    assertThat(ticked.routeCounter()).isEqualTo(flight.routeCounter() + 1);
    assertThat(ticked.change()).isNotNull();
    assertThat(job(ticked, 1, ore, TradeSide.SALE).plannedScu()).isEqualTo(60);
    assertThat(job(ticked, 0, gas, TradeSide.PURCHASE).plannedScu()).isEqualTo(40);
    assertThat(ticked.planned()).isEqualByComparingTo("5400");
    assertThat(ticked.undoSteps()).isZero();

    MemberFlight unticked = world.untick(ticked, job(ticked, 0, ore, TradeSide.PURCHASE));

    assertThat(unticked.route()).isEqualTo(flight.route());
    assertThat(unticked.loadingJobs())
        .extracting(FlightLoadingJob::commodityId, FlightLoadingJob::plannedScu)
        .containsExactlyElementsOf(
            flight.loadingJobs().stream()
                .map(job -> tuple(job.commodityId(), job.plannedScu()))
                .toList());
  }

  @Test
  void untickingAfterAnotherTickPlansAnew_soThatNoCargoAboardLosesItsSale() {
    MemberFlight flight = world.flying(a, c);
    MemberFlight less = world.tick(flight, job(flight, 0, ore, TradeSide.PURCHASE), 60, "100");
    MemberFlight both = world.tick(less, job(less, 0, gas, TradeSide.PURCHASE));
    assertThat(both.routeCounter()).isEqualTo(less.routeCounter());

    MemberFlight unticked = world.untick(both, job(both, 0, ore, TradeSide.PURCHASE));

    assertThat(job(unticked, 0, gas, TradeSide.PURCHASE).actualScu()).isEqualTo(40);
    assertThat(job(unticked, 1, gas, TradeSide.SALE).plannedScu()).isEqualTo(40);
    assertThat(job(unticked, 0, ore, TradeSide.PURCHASE).plannedScu()).isEqualTo(60);
  }

  @Test
  void aShipCannotTradeWhatItHasNotOrCannotHold() {
    MemberFlight flight = world.flying(world.request(10_000L), a, c);
    FlightLoadingJob bought = job(flight, 0, ore, TradeSide.PURCHASE);

    outOfBounds(() -> world.tick(flight, bought, 101, null));
    outOfBounds(() -> world.tick(flight, bought, 100, "100.01"));
    MemberFlight ticked = world.tick(flight, bought);
    MemberFlight arrived = world.on(ticked, 2);
    outOfBounds(() -> world.tick(arrived, job(arrived, 1, ore, TradeSide.SALE), 101, null));
    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_POSITION_INVALID,
        () -> world.untick(arrived, job(arrived, 0, ore, TradeSide.PURCHASE)));

    assertThat(changes.show(world.member())).isEqualTo(arrived);
  }

  @Test
  void anEditReplacesTheRouteAndCanBeUndoneAndRepeated() {
    MemberFlight flight = world.flying(a, c);

    RouteJob job = world.edited(flight, a, b, c);
    MemberFlight edited = changes.show(world.member());

    assertThat(job.result().refusal()).isNull();
    assertThat(FlightWorld.terminals(edited)).containsExactly(a, b, c);
    assertThat(edited.routeCounter()).isEqualTo(flight.routeCounter() + 1);
    assertThat(edited.undoSteps()).isEqualTo(1);
    MemberFlight undone = changes.undo(world.writer, flight.id(), edited.routeCounter());
    assertThat(undone.route()).isEqualTo(flight.route());
    assertThat(undone.redoSteps()).isEqualTo(1);
    MemberFlight redone = changes.redo(world.writer, flight.id(), undone.routeCounter());
    assertThat(redone.route()).isEqualTo(edited.route());
    assertThat(redone.redoSteps()).isZero();
    MemberFlight nothingLeft = changes.redo(world.writer, flight.id(), redone.routeCounter());
    assertThat(nothingLeft).isEqualTo(redone);
    isStale(() -> changes.undo(world.writer, flight.id(), flight.routeCounter()));

    MemberFlight ticked = world.tick(redone, job(redone, 0, ore, TradeSide.PURCHASE));

    assertThat(ticked.undoSteps()).isZero();
  }

  @Test
  void anEditOfAnOlderRouteIsRefused() {
    MemberFlight flight = world.flying(a, c);
    world.edited(flight, a, b, c);

    isStale(() -> world.edited(flight, a, c, d));
    assertThat(FlightWorld.terminals(changes.show(world.member()))).containsExactly(a, b, c);
  }

  @Test
  void whatIsFlownStaysInAnEdit() {
    MemberFlight flight = world.flying(a, b, c);
    MemberFlight ticked =
        flight.loadingJobs().stream()
            .filter(job -> job.stop() == 0)
            .reduce(
                flight,
                (now, planned) ->
                    world.tick(now, job(now, 0, planned.commodityId(), planned.side())),
                (_, later) -> later);
    MemberFlight towards = world.on(ticked, 1);

    refuses(TradeRouteProblemCode.TRADE_ROUTE_STOPS_INVALID, () -> world.edited(towards, a, c, b));
    world.edited(towards, a, b, d);
    MemberFlight edited = changes.show(world.member());

    assertThat(FlightWorld.terminals(edited)).containsExactly(a, b, d);
    assertThat(edited.loadingJobs().stream().filter(job -> job.stop() == 0))
        .allMatch(job -> job.actualScu() != null);
    MemberFlight arrived = world.on(edited, 2);
    assertThat(arrived.undoSteps()).isZero();
  }

  @Test
  void aMarkIsStoredWithoutANewPlan_andOnlyAtAnOpenStop() {
    MemberFlight flight = world.flying(a, b, c);
    RouteMark open = new RouteMark(c, ore, TradeSide.SALE, 40);

    MemberFlight marked = mark(flight, List.of(open));

    assertThat(marked.route().marks()).containsExactly(open);
    assertThat(marked.route().lots()).isEqualTo(flight.route().lots());
    assertThat(marked.routeCounter()).isEqualTo(flight.routeCounter() + 1);
    MemberFlight arrived = world.on(marked, 2);
    RouteMark passed = new RouteMark(a, ore, TradeSide.PURCHASE, 0);
    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_MARK_INVALID, () -> mark(arrived, List.of(open, passed)));
    assertThat(mark(arrived, List.of()).route().marks()).isEmpty();
  }

  @Test
  void goingBackLosesNoOpenLoadingJob_andTickingOneGivesItsCargoASale() {
    MemberFlight flight = world.flying(a, c);
    FlightLoadingJob open = job(flight, 0, ore, TradeSide.PURCHASE);
    MemberFlight towards = world.on(flight, 1);
    assertThat(world.edited(towards, a, c, d).result().refusal()).isNull();
    MemberFlight back = world.back(changes.show(world.member()));
    assertThat(job(back, 0, ore, TradeSide.PURCHASE)).isEqualTo(open);

    MemberFlight marked = mark(back, List.of(new RouteMark(c, gas, TradeSide.SALE, 0)));
    assertThat(job(marked, 0, ore, TradeSide.PURCHASE)).isEqualTo(open);
    MemberFlight undone = changes.undo(world.writer, flight.id(), marked.routeCounter());
    assertThat(job(undone, 0, ore, TradeSide.PURCHASE)).isEqualTo(open);
    MemberFlight redone = changes.redo(world.writer, flight.id(), undone.routeCounter());
    assertThat(job(redone, 0, ore, TradeSide.PURCHASE)).isEqualTo(open);

    MemberFlight ticked = world.tick(redone, open);

    assertThat(soldScu(ticked, ore)).isEqualTo(100);
    MemberFlight unticked = world.untick(ticked, job(ticked, 0, ore, TradeSide.PURCHASE));
    assertThat(job(unticked, 0, ore, TradeSide.PURCHASE).actualScu()).isNull();
  }

  @Test
  void untickingThatPlansAnewForgetsTheEditsThatCountOnTheTick() {
    MemberFlight flight = world.flying(a, c);
    MemberFlight less = world.tick(flight, job(flight, 0, ore, TradeSide.PURCHASE), 60, "100");
    world.edited(less, a, b, c);
    MemberFlight edited = changes.show(world.member());
    assertThat(edited.undoSteps()).isEqualTo(1);

    MemberFlight unticked = world.untick(edited, job(edited, 0, ore, TradeSide.PURCHASE));

    assertThat(unticked.routeCounter()).isGreaterThan(edited.routeCounter());
    assertThat(unticked.undoSteps()).isZero();
    assertThat(unticked.redoSteps()).isZero();
  }

  @Test
  void aFlightIsFinishedAtItsLastStopOnly_andTellsNoTime() {
    MemberFlight flight = world.flying(a, c);
    MemberFlight bought = world.tick(flight, job(flight, 0, ore, TradeSide.PURCHASE));
    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_POSITION_INVALID,
        () -> ending.finish(world.owner, flight.id(), flight.routeCounter()));
    MemberFlight arrived = world.on(bought, 2);
    MemberFlight sold = world.tick(arrived, job(arrived, 1, ore, TradeSide.SALE), 100, "160");

    UUID entry = ending.finish(world.owner, flight.id(), sold.routeCounter());

    refuses(TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT, () -> changes.show(world.member()));
    FlightHistoryDetail ended = history.show(world.member(), entry);
    assertThat(ended.line())
        .returns(FlightOutcome.FINISHED, line -> line.outcome())
        .returns(2, line -> line.stopReached())
        .returns(2, line -> line.stops());
    assertThat(ended.line().earned()).isEqualByComparingTo("6000");
    assertThat(ended.line().planned()).isEqualByComparingTo("7000");
    assertThat(ended.trades()).extracting(trade -> trade.actualScu()).containsExactly(100, 100);
    assertThat(ended.route().seconds()).isNull();
    assertThat(ended.route().legs()).allMatch(leg -> leg.seconds() == null);
  }

  @Test
  void anEndedFlightIsPlannedAgainSavedAndDeleted() {
    MemberFlight flight = world.flying(a, c);
    UUID entry = ending.abandon(world.owner, flight.id(), flight.routeCounter());

    RouteJob again = history.planAgain(world.owner, entry);
    SavedRouteSummary kept = history.save(world.owner, entry, new SavedRouteLabel("Ore run", null));

    assertThat(again.ships()).hasSize(1);
    assertThat(kept.title()).isEqualTo(flight.route().title());
    assertThat(kept.profit()).isEqualByComparingTo("7000");
    refuses(TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT, () -> changes.show(world.member()));
    history.delete(world.member(), entry);
    assertThatThrownBy(() -> history.show(world.member(), entry))
        .isInstanceOf(NotFoundException.class);
    assertThat(history.list(world.member())).isEmpty();
  }

  @Test
  void anEditMadeOnTheDesktopIsUndoneFromThePhone() {
    MemberFlight flight = world.flying(a, c);
    world.edited(flight, FlightDevice.DESKTOP, a, b, c);
    MemberFlight edited = changes.show(world.member());
    assertThat(edited.lastDevice()).isEqualTo(FlightDevice.DESKTOP);
    assertThat(FlightWorld.terminals(edited)).containsExactly(a, b, c);

    MemberFlight undone =
        changes.undo(
            new FlightWriter(world.owner, FlightDevice.PHONE), flight.id(), edited.routeCounter());

    assertThat(undone.route()).isEqualTo(flight.route());
    assertThat(undone.lastDevice()).isEqualTo(FlightDevice.PHONE);
  }

  @Test
  void aStaleTickCountsOneConflict_andNoWriteOfAFlightIsAudited() {
    double before = loadingConflicts();
    MemberFlight flight = world.flying(a, c);
    FlightLoadingJob bought = job(flight, 0, ore, TradeSide.PURCHASE);

    MemberFlight ticked = world.tick(flight, bought);
    isStale(() -> world.tick(flight, bought));
    ending.abandon(world.owner, ticked.id(), ticked.routeCounter());

    assertThat(loadingConflicts()).isEqualTo(before + 1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM audit_event WHERE actor_user_id = ?",
                Long.class,
                world.member()))
        .isZero();
  }

  @Test
  void theFlightAndTheHistoryGoWithTheAccount() {
    MemberFlight first = world.flying(a, c);
    ending.abandon(world.owner, first.id(), first.routeCounter());
    world.flying(a, b);

    jdbc.update("DELETE FROM user_roles WHERE user_id = ?", world.member());
    jdbc.update("DELETE FROM app_user WHERE id = ?", world.member());

    for (String table : List.of("trade_route_flight", "trade_route_flight_history")) {
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM " + table + " WHERE user_id = ?",
                  Long.class,
                  world.member()))
          .as(table)
          .isZero();
    }
  }

  @Test
  void aMemberKeepsAHundredEndedFlights() {
    MemberFlight flight = world.flying(a, c);
    UUID first = ending.abandon(world.owner, flight.id(), flight.routeCounter());
    jdbc.update(
        """
        INSERT INTO trade_route_flight_history (id, user_id, source_kind, outcome, stop_reached,
          stop_count, ship_count, title, earned_profit, planned_profit, ended_at, request, ships,
          route, loading_jobs, data_version)
        SELECT gen_random_uuid(), user_id, source_kind, outcome, stop_reached, stop_count,
          ship_count, title, earned_profit, planned_profit, ended_at + n * interval '1 second',
          request, ships, route, loading_jobs, data_version
        FROM trade_route_flight_history, generate_series(1, 99) n WHERE id = ?
        """,
        first);
    assertThat(history.list(world.member())).hasSize(100);

    MemberFlight next = world.flying(a, b);
    jdbc.update(
        "UPDATE trade_route_flight_history SET ended_at = ended_at - interval '1 hour'"
            + " WHERE user_id = ?",
        world.member());
    UUID last = ending.abandon(world.owner, next.id(), next.routeCounter());

    assertThat(history.list(world.member()))
        .hasSize(100)
        .extracting(line -> line.id())
        .startsWith(last)
        .doesNotContain(first);
  }

  @Test
  void anUntouchedFlightExpires_andAnOldEntryIsDeleted() {
    MemberFlight flight = world.flying(a, c);
    age("trade_route_flight", "last_write_at", 6);
    cleanup.run();
    assertThat(changes.show(world.member()).id()).isEqualTo(flight.id());

    age("trade_route_flight", "last_write_at", 2);
    assertThat(cleanup.run()).isPositive();

    refuses(TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT, () -> changes.show(world.member()));
    assertThat(history.list(world.member()))
        .singleElement()
        .returns(FlightOutcome.EXPIRED, line -> line.outcome());
    age("trade_route_flight_history", "ended_at", 91);
    cleanup.run();
    assertThat(history.list(world.member())).isEmpty();
  }

  @Test
  void theFlownRouteReplacesTheSavedOneItCameFrom() {
    RouteJob planned = world.planned(world.request(null), a, c);
    SavedRouteSummary route =
        saved.save(
            world.owner,
            new SavedRouteCreateRequest(new RouteBase(planned.id(), 0), "Ore run", null, null));
    MemberFlight flight =
        starting.start(
            world.writer,
            new FlightStartRequest(
                UUID.randomUUID(),
                planned.id(),
                0,
                FlightSourceKind.SAVED,
                route.id(),
                null,
                null,
                null));
    world.edited(flight, a, b, c);
    MemberFlight edited = changes.show(world.member());

    isStale(() ->
        saved.replaceContent(
            world.owner,
            route.id(),
            new SavedRouteContentRequest(
                FlightWorld.baseOf(flight), route.contentVersion(), null)));
    SavedRouteSummary written =
        saved.replaceContent(
            world.owner,
            route.id(),
            new SavedRouteContentRequest(FlightWorld.baseOf(edited), route.contentVersion(), null));

    assertThat(edited.savedRouteId()).isEqualTo(route.id());
    assertThat(edited.unitRouteId()).isNull();
    assertThat(edited.sourceName()).isEqualTo("Ore run");
    assertThat(written.stops()).isEqualTo(3);
    assertThat(written.contentVersion()).isEqualTo(route.contentVersion() + 1);
    assertThat(changes.show(world.member()).id()).isEqualTo(flight.id());
  }

  @Test
  void theFlownRouteIsSavedAsARouteOfItsOwn() {
    MemberFlight flight = world.flying(a, c);
    world.edited(flight, a, b, c);
    MemberFlight edited = changes.show(world.member());

    SavedRouteSummary kept =
        saved.save(
            world.owner,
            new SavedRouteCreateRequest(FlightWorld.baseOf(edited), "Ore run", null, null));

    assertThat(kept.title()).isEqualTo(edited.route().title());
    assertThat(kept.stops()).isEqualTo(3);
    isStale(() ->
        saved.save(
            world.owner,
            new SavedRouteCreateRequest(FlightWorld.baseOf(flight), "Older", null, null)));
  }

  @Test
  void aStartWhoseReplacedFlightEndsMeanwhileStillStarts() {
    MemberFlight first = world.flying(a, c);
    UUID job = world.planned(world.request(null), a, b).id();

    MemberFlight second =
        new HeldRows(context)
            .<MemberFlight>holding(
                List.of(() -> start(job, first.id())),
                "DELETE FROM trade_route_flight WHERE id = ?",
                first.id())
            .getFirst();

    assertThat(FlightWorld.terminals(second)).containsExactly(a, b);
  }

  @Test
  void aFlightThatDoesNotEndIsNotCounted() {
    MemberFlight flight = world.flying(a, c);
    double before = ended("abandoned");

    new TransactionTemplate(context.getBean(PlatformTransactionManager.class))
        .executeWithoutResult(transaction -> {
          ending.abandon(world.owner, flight.id(), flight.routeCounter());
          transaction.setRollbackOnly();
        });

    assertThat(ended("abandoned")).isEqualTo(before);
    ending.abandon(world.owner, flight.id(), flight.routeCounter());
    assertThat(ended("abandoned")).isEqualTo(before + 1);
  }

  @Test
  void aSoldShipKeepsItsFrozenValues() {
    var type = world.hangar.shipType("Hauler", true, CommittedTradeMarket::makeHauler);
    var ship = world.hangar.ship(world.hangar.member("two"), type);
    jdbc.update("UPDATE ship SET owner_id = ? WHERE id = ?", world.member(), ship.getId());
    world.market.publish();
    MemberFlight flight =
        world.flying(
            FlightWorld.requestOf(
                new RouteShipEntry(null, null, ship.getId(), null, 0, null, null, null)),
            a,
            c);
    assertThat(flight.shipStates().getFirst())
        .returns(false, state -> state.gone())
        .returns(false, state -> state.valuesChanged());

    jdbc.update("DELETE FROM ship WHERE id = ?", ship.getId());
    MemberFlight without = changes.show(world.member());

    assertThat(without.shipStates().getFirst().gone()).isTrue();
    assertThat(without.ships()).isEqualTo(flight.ships());
    MemberFlight ticked = world.tick(without, job(without, 0, ore, TradeSide.PURCHASE), 50, null);
    assertThat(ticked.change()).isNotNull();
    MemberFlight taken = changes.takeShips(world.writer, flight.id(), ticked.routeCounter());
    assertThat(taken.ships()).isEqualTo(flight.ships());
  }

  @Test
  void changedValuesAreTakenOverOnAClick_unlessTheCargoAboardDoesNotFit() {
    var type = world.hangar.shipType("Hauler", true, CommittedTradeMarket::makeHauler);
    var ship = world.hangar.ship(world.hangar.member("two"), type);
    jdbc.update("UPDATE ship SET owner_id = ? WHERE id = ?", world.member(), ship.getId());
    MemberFlight flight =
        world.flying(
            FlightWorld.requestOf(
                new RouteShipEntry(null, null, ship.getId(), null, 0, null, null, null)),
            a,
            c);
    hold(type.getId(), 80);

    MemberFlight changed = changes.show(world.member());
    assertThat(changed.shipStates().getFirst().valuesChanged()).isTrue();
    assertThat(job(changed, 0, ore, TradeSide.PURCHASE).plannedScu()).isEqualTo(100);
    MemberFlight taken =
        changes.takeShips(
            new FlightWriter(world.owner, FlightDevice.DESKTOP),
            flight.id(),
            changed.routeCounter());
    assertThat(taken.lastDevice()).isEqualTo(FlightDevice.DESKTOP);

    assertThat(job(taken, 0, ore, TradeSide.PURCHASE).plannedScu()).isEqualTo(80);
    assertThat(taken.shipStates().getFirst().valuesChanged()).isFalse();
    MemberFlight loaded = world.tick(taken, job(taken, 0, ore, TradeSide.PURCHASE));
    hold(type.getId(), 60);
    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_CARGO_ABOARD,
        () -> changes.takeShips(world.writer, flight.id(), loaded.routeCounter()));
    assertThat(changes.show(world.member()).ships()).isEqualTo(taken.ships());
  }

  @Test
  void aShipToldAnotherReasonButTheSameValuesHasNotChanged() {
    var type = world.hangar.shipType("Hauler", true, CommittedTradeMarket::makeHauler);
    var ship = world.hangar.ship(world.hangar.member("two"), type);
    jdbc.update("UPDATE ship SET owner_id = ? WHERE id = ?", world.member(), ship.getId());
    MemberFlight flight =
        world.flying(
            FlightWorld.requestOf(
                new RouteShipEntry(null, null, ship.getId(), null, 0, null, null, null)),
            a,
            c);
    boolean estimated = flight.ships().getFirst().values().scuEstimated();
    jdbc.update(
        "UPDATE trade_route_flight SET ships = jsonb_set(ships, '{0,values,scuEstimated}',"
            + " to_jsonb(?)) WHERE id = ?",
        !estimated,
        flight.id());

    MemberFlight told = changes.show(world.member());

    assertThat(told.ships().getFirst().values().scuEstimated()).isNotEqualTo(estimated);
    assertThat(told.shipStates().getFirst().valuesChanged()).isFalse();
  }

  @Test
  void everyWriteShowsTheKindOfDeviceItCameFrom() {
    FlightWriter phone = new FlightWriter(world.owner, FlightDevice.PHONE);
    FlightWriter desktop = new FlightWriter(world.owner, FlightDevice.DESKTOP);
    MemberFlight flight = world.flying(a, c);
    assertThat(flight.lastDevice()).isNull();

    MemberFlight moved = progress.step(phone, flight.id(), new FlightStepRequest(0, 1, 0));
    assertThat(moved.lastDevice()).isEqualTo(FlightDevice.PHONE);
    MemberFlight back = progress.step(desktop, flight.id(), new FlightStepRequest(1, 0, 1));
    assertThat(back.lastDevice()).isEqualTo(FlightDevice.DESKTOP);
    FlightLoadingJob buys = job(back, 0, ore, TradeSide.PURCHASE);
    MemberFlight ticked =
        progress.tick(
            phone, flight.id(), buys.id(), new FlightTickRequest(true, null, null, buys.version()));
    assertThat(ticked.lastDevice()).isEqualTo(FlightDevice.PHONE);
    RouteMark mark = new RouteMark(c, gas, TradeSide.SALE, 0);
    MemberFlight marked =
        changes.mark(
            desktop, flight.id(), new FlightMarksRequest(List.of(mark), ticked.routeCounter()));
    assertThat(marked.lastDevice()).isEqualTo(FlightDevice.DESKTOP);
    MemberFlight undone = changes.undo(phone, flight.id(), marked.routeCounter());
    assertThat(undone.lastDevice()).isEqualTo(FlightDevice.PHONE);
    MemberFlight redone = changes.redo(world.writer, flight.id(), undone.routeCounter());
    assertThat(redone.lastDevice()).isNull();
  }

  @Test
  void anEditJobShowsTheKindOfDeviceItWasStartedOn() {
    MemberFlight flight = world.flying(a, c);

    world.edited(flight, FlightDevice.PHONE, a, b, c);

    MemberFlight edited = changes.show(world.member());
    assertThat(FlightWorld.terminals(edited)).containsExactly(a, b, c);
    assertThat(edited.lastDevice()).isEqualTo(FlightDevice.PHONE);
  }

  @Test
  void newPricesWaitForAClick() {
    MemberFlight flight = world.flying(a, c);

    world.market.sellAt(c, ore, "190");

    MemberFlight later = changes.show(world.member());
    assertThat(later.pricesChanged()).isTrue();
    assertThat(later.route()).isEqualTo(flight.route());
    world.edited(later, a, c);
    MemberFlight planned = changes.show(world.member());
    assertThat(planned.pricesChanged()).isFalse();
    assertThat(planned.planned()).isEqualByComparingTo(BigDecimal.valueOf(9_000));
  }

  @Test
  void anotherMembersFlightAnswersLikeNone() {
    MemberFlight flight = world.flying(a, c);
    UUID entry = ending.abandon(world.owner, flight.id(), flight.routeCounter());
    MemberFlight mine = world.flying(a, c);
    JobOwner other = new JobOwner(world.hangar.member("other").getId(), RouteJobChannel.WEB);

    refuses(TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT, () -> changes.show(other.memberId()));
    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT,
        () -> progress.step(FlightWriter.of(other), mine.id(), new FlightStepRequest(0, 1, 0)));
    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT,
        () -> ending.abandon(other, mine.id(), mine.routeCounter()));
    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT,
        () -> changes.undo(FlightWriter.of(other), mine.id(), mine.routeCounter()));
    assertThatThrownBy(() -> history.show(other.memberId(), entry))
        .isInstanceOf(NotFoundException.class);
    assertThatThrownBy(() -> history.delete(other.memberId(), entry))
        .isInstanceOf(NotFoundException.class);
    assertThat(history.list(other.memberId())).isEmpty();
  }

  private MemberFlight start(UUID job, UUID replaced) {
    return starting.start(
        world.writer,
        new FlightStartRequest(
            UUID.randomUUID(), job, 0, FlightSourceKind.COMPUTED, null, null, replaced, null));
  }

  private double loadingConflicts() {
    return context
        .getBean(MeterRegistry.class)
        .get("basetool.traderoute.flight.conflicts")
        .tag("part", "loading")
        .counter()
        .count();
  }

  private double ended(String outcome) {
    return context
        .getBean(MeterRegistry.class)
        .get("basetool.traderoute.flights")
        .tag("outcome", outcome)
        .counter()
        .count();
  }

  private MemberFlight step(MemberFlight flight, int from, int to) {
    int counter = changes.show(world.member()).stepCounter();
    return progress.step(world.writer, flight.id(), new FlightStepRequest(from, to, counter));
  }

  private MemberFlight mark(MemberFlight flight, List<RouteMark> marks) {
    return changes.mark(
        world.writer, flight.id(), new FlightMarksRequest(marks, flight.routeCounter()));
  }

  private static FlightLoadingJob job(
      MemberFlight flight, int stop, UUID commodity, TradeSide side) {
    return FlightWorld.job(flight, stop, commodity, side);
  }

  private static int soldScu(MemberFlight flight, UUID commodity) {
    return flight.loadingJobs().stream()
        .filter(job -> job.commodityId().equals(commodity) && job.side() == TradeSide.SALE)
        .mapToInt(FlightLoadingJob::plannedScu)
        .sum();
  }

  /** Moves a time of the member's rows some days back. */
  private void age(String table, String column, int days) {
    jdbc.update(
        "UPDATE %s SET %s = %s - ? * interval '1 day' WHERE user_id = ?"
            .formatted(table, column, column),
        days,
        world.member());
  }

  private void hold(UUID shipType, int scu) {
    jdbc.update("UPDATE ship_type SET scu = ? WHERE id = ?", scu, shipType);
  }

  private static void outOfBounds(ThrowingCallable call) {
    refuses(TradeRouteProblemCode.TRADE_ROUTE_TICK_OUT_OF_BOUNDS, call);
  }

  private static void refuses(TradeRouteProblemCode code, ThrowingCallable call) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            refusal -> assertThat(refusal.getProblemCode()).isEqualTo(code));
  }

  private static void isStale(ThrowingCallable call) {
    assertThatThrownBy(call).isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  /** Lists terminal, commodity, side, lowest and highest price of what members handed on. */
  private List<Tuple> memberPrices() {
    return jdbc.query(
        "SELECT p.terminal_id, p.material_id, d.side, d.lowest, d.highest"
            + " FROM trade_price_member_day d JOIN material_price p ON p.id = d.material_price_id"
            + " WHERE p.terminal_id IN (?, ?)",
        (row, _) ->
            tuple(
                row.getObject("terminal_id", UUID.class),
                row.getObject("material_id", UUID.class),
                row.getString("side"),
                row.getBigDecimal("lowest").stripTrailingZeros().toPlainString(),
                row.getBigDecimal("highest").stripTrailingZeros().toPlainString()),
        a,
        c);
  }

  private double memberReports(@NotNull String outcome) {
    return context
        .getBean(MeterRegistry.class)
        .get("basetool.trade.price.member.reports")
        .tag("outcome", outcome)
        .counter()
        .count();
  }
}
