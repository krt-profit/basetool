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

import static de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionFlightWorld.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionEndObserver;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HeldRows;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightDevice;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightLoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightMarksRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOutcome;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStartRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStepRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightTickRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEdit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.WhilePlanned;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightChanges;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnding;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightHistory;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightProgress;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightStarting;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightWriter;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.awaitility.Awaitility;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The one flight of a mission route (REQ-TRADE-136, REQ-TRADE-137, REQ-TRADE-152). */
@SpringBootTest
class MissionFlightsTest {

  private static final String ROUTE = "SELECT id FROM trade_route_mission WHERE id = ? FOR UPDATE";

  /** A leg and a stop for each of the two stops after the first one. */
  private static final int STEPS_TO_LAST_STOP = 4;

  @Autowired private ApplicationContext context;
  @Autowired private MissionFlights flights;
  @Autowired private MissionRouteService routes;
  @Autowired private MissionEndObserver missionEnd;
  @Autowired private FlightStarting starting;
  @Autowired private FlightProgress progress;
  @Autowired private FlightChanges changes;
  @Autowired private FlightEnding ending;
  @Autowired private FlightHistory history;
  @Autowired private MissionRouteJobs copies;
  @Autowired private RouteJobs jobs;
  @Autowired private SquadronRepository squadrons;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private PlatformTransactionManager transactions;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private MissionFlightWorld world;

  @BeforeEach
  void setUp() {
    world = new MissionFlightWorld(context, committed);
  }

  @AfterEach
  void forgetTheAudit() {
    world.close();
  }

  @Test
  void twoStartsAtOnceMakeOneFlight() {
    List<UUID> started =
        new HeldRows(context)
            .holding(List.of(startOf(world.manager), startOf(world.pilot)), ROUTE, world.routeId);

    assertThat(started.getFirst()).isEqualTo(started.getLast());
    assertThat(world.audited()).extracting("type").containsExactly("MISSION_FLIGHT_STARTED");
  }

  @Test
  void aRepeatedStartShowsItsFlightAndTellsNobody() {
    UUID startId = UUID.randomUUID();
    MemberFlight flight = start(world.pilot, startId);
    MemberFlight moved = step(world.pilot, flight);

    assertThat(start(world.pilot, startId)).isEqualTo(moved);
    assertThat(start(world.manager).startId()).isEqualTo(startId);
    assertThat(world.audited())
        .extracting("type")
        .containsExactly("MISSION_FLIGHT_STARTED", "MISSION_FLIGHT_POSITION_STEPPED");
  }

  @Test
  void aStartThatLandsAfterItsFlightEndedStartsNothingForTheCrew() {
    UUID startId = UUID.randomUUID();
    abandon(world.manager, start(world.pilot, startId));

    answers(TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_START_USED, () -> start(world.pilot, startId));

    assertThat(running()).isZero();
    assertThat(world.audited())
        .extracting("type")
        .containsExactly("MISSION_FLIGHT_STARTED", "MISSION_FLIGHT_ENDED");
    MemberFlight next = start(world.manager);
    assertThat(start(world.pilot, startId).id()).isEqualTo(next.id());
  }

  @Test
  void theFleetFliesTheStoredPlan() {
    final MemberFlight flight = start(world.pilot);
    jdbc.update("UPDATE trade_route_mission SET name = 'Long haul' WHERE id = ?", world.routeId);

    assertThat(flight.sourceKind()).isEqualTo(FlightSourceKind.MISSION);
    assertThat(flight.sourceName()).isEqualTo("Haul");
    assertThat(flight.route().stops())
        .extracting(stop -> stop.terminalId())
        .containsExactly(world.market.a, world.market.c, world.market.a);
    assertThat(flight.mission())
        .returns(world.missionId, part -> part.missionId())
        .returns(List.of(world.unitId), part -> part.unitIds())
        .returns(true, part -> part.flies())
        .returns(false, part -> part.manages());
    MemberFlight watched = as(world.reader, () -> flights.show(world.missionId, world.routeId));
    assertThat(watched.sourceName()).isEqualTo("Long haul");
    assertThat(watched.mission()).returns(false, part -> part.flies());
  }

  @Test
  void aReaderIsRefusedEveryWrite() {
    refused(() -> start(world.reader));
    MemberFlight flight = start(world.pilot);
    FlightLoadingJob job = flight.loadingJobs().getFirst();

    refused(() -> step(world.reader, flight));
    refused(() -> tick(world.reader, flight, job));
    refused(() -> mark(world.reader, flight, 0));
    refused(() ->
        as(world.reader, () -> changes.undo(on(world.reader), flight.id(), flight.routeCounter())));
    refused(() -> abandon(world.reader, flight));
    refused(() -> as(world.reader, () -> world.ended(world.reader, edit(flight))));
    refused(() -> writeBack(world.reader, contentOf(flight)));
  }

  @Test
  void aReaderIsRefusedARedoTheCrewMayMake() {
    MemberFlight marked = mark(world.pilot, start(world.pilot), 0);
    MemberFlight undone =
        as(world.pilot, () -> changes.undo(on(world.pilot), marked.id(), marked.routeCounter()));

    refused(() -> redo(world.reader, undone));
    assertThat(redo(world.pilot, undone).redoSteps()).isZero();
  }

  @Test
  void aReaderIsRefusedTheFinishTheCrewMayMake() {
    MemberFlight arrived = start(world.pilot);
    while (arrived.step() < STEPS_TO_LAST_STOP) {
      arrived = step(world.pilot, arrived);
    }
    MemberFlight last = arrived;

    refused(() -> finish(world.reader, last));
    assertThat(running()).isOne();
    finish(world.pilot, last);
    assertThat(running()).isZero();
  }

  @Test
  void onlyTheMissionsManagerGivesTheFlightUp() {
    MemberFlight flight = start(world.pilot);

    refused(() -> abandon(world.pilot, flight));
    UUID entry = abandon(world.manager, flight);

    assertThat(as(world.reader, () -> flights.ended(world.missionId, world.routeId)))
        .singleElement()
        .returns(entry, line -> line.id())
        .returns(FlightOutcome.ABANDONED, line -> line.outcome());
    assertThat(history.list(world.pilot.memberId())).isEmpty();
    assertThat(history.list(world.manager.memberId())).isEmpty();
    answers(
        TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT,
        () -> as(world.reader, () -> flights.show(world.missionId, world.routeId)));
  }

  @Test
  void aReaderOutsideTheFleetFliesTheStoredPlanAsTheirOwnFlight() {
    MemberFlight fleets = start(world.pilot);
    UUID copy =
        as(world.reader, () -> copies.copy(world.reader, world.missionId, world.routeId)).id();
    RouteJob ended =
        Awaitility.await()
            .pollInSameThread()
            .until(() -> jobs.read(copy, world.reader), read -> read.status().isEnded());

    MemberFlight own =
        as(
            world.reader,
            () ->
                starting.start(
                    on(world.reader),
                    new FlightStartRequest(
                        UUID.randomUUID(),
                        ended.id(),
                        0,
                        FlightSourceKind.COMPUTED,
                        null,
                        null,
                        null,
                        null)));

    assertThat(own.mission()).isNull();
    assertThat(own.route().stops())
        .extracting(stop -> stop.terminalId())
        .containsExactly(world.market.a, world.market.c, world.market.a);
    assertThat(own.ships()).allSatisfy(ship -> assertThat(ship.hangarShipId()).isNull());
    MemberFlight moved =
        progress.step(
            on(world.reader),
            own.id(),
            new FlightStepRequest(own.step(), own.step() + 1, own.stepCounter()));
    assertThat(moved.step()).isEqualTo(1);
    assertThat(as(world.pilot, () -> flights.show(world.missionId, world.routeId)).step())
        .isEqualTo(fleets.step());
  }

  @Test
  void thePersonalFlightStaysFree() {
    MemberFlight flight = start(world.pilot);

    MemberFlight own =
        as(
            world.pilot,
            () ->
                starting.start(
                    on(world.pilot),
                    new FlightStartRequest(
                        UUID.randomUUID(),
                        world.ended(world.pilot, world.newRoute()).id(),
                        0,
                        FlightSourceKind.COMPUTED,
                        null,
                        null,
                        null,
                        null)));

    assertThat(own.mission()).isNull();
    assertThat(own.startId()).isNotNull();
    assertThat(flight.startId()).isNotNull();
    assertThat(flight.startedFrom()).isNull();
    assertThat(own.id()).isNotEqualTo(flight.id());
    assertThat(as(world.pilot, () -> flights.show(world.missionId, world.routeId)).id())
        .isEqualTo(flight.id());
  }

  @Test
  void whoeverIsResponsibleForAUnitFliesWithoutBeingInItsCrew() {
    world.dismissPilot();
    refused(() -> start(world.reader));

    jdbc.update(
        "UPDATE mission_unit SET responsible_user_id = ? WHERE id = ?",
        world.reader.memberId(),
        world.unitId);

    assertThat(start(world.reader).mission()).returns(true, part -> part.flies());
  }

  @Test
  void aFlightOfAnUnseenMissionAnswersLikeNone() {
    MemberFlight flight = start(world.pilot);
    String tag = "M" + world.missionId.toString().substring(0, 8);
    UUID unit =
        committed.orgUnit(
            OrgUnitFixtures.persistedSquadron(squadrons, "Mission " + tag, tag, null).getId());
    jdbc.update(
        "UPDATE mission SET is_internal = true, owning_org_unit_id = ? WHERE id = ?",
        unit,
        world.missionId);
    JobOwner stranger = MissionFlightWorld.web(UUID.randomUUID());

    answers(TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT, () -> step(stranger, flight));
  }

  @Test
  void aCrewMemberWhoLeftFliesNoMore() {
    MemberFlight flight = start(world.pilot);

    world.dismissPilot();

    refused(() -> step(world.pilot, flight));
    assertThat(step(world.manager, flight).step()).isEqualTo(1);
  }

  @Test
  void theExchangeNeverReachesAMissionFlight() {
    MemberFlight flight = start(world.pilot);
    JobOwner client = new JobOwner(world.pilot.memberId(), new RouteJobChannel("client"));

    answers(TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT, () -> step(client, flight));
    answers(
        TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT,
        () -> as(world.pilot, () -> changes.show(world.pilot.memberId())));
  }

  @Test
  void everyWriteIsAuditedOnceForWhoeverDidIt() {
    MemberFlight flight = start(world.pilot);
    MemberFlight ticked = tick(world.pilot, flight, flight.loadingJobs().getFirst());
    MemberFlight marked = mark(world.manager, mark(world.manager, ticked, 0), 5);
    MemberFlight undone =
        as(
            world.manager,
            () -> changes.undo(on(world.manager), flight.id(), marked.routeCounter()));
    abandon(world.manager, undone);

    assertThat(ticked.loadingJobs().getFirst().tickedBy())
        .returns(world.pilot.memberId(), member -> member.id());
    assertThat(ticked.lastDevice()).isNull();
    assertThat(world.audited())
        .extracting("type", "actor")
        .containsExactly(
            tuple("MISSION_FLIGHT_STARTED", world.pilot.memberId()),
            tuple("MISSION_FLIGHT_LOADING_JOB_CHANGED", world.pilot.memberId()),
            tuple("MISSION_FLIGHT_MARK_SET", world.manager.memberId()),
            tuple("MISSION_FLIGHT_MARK_SET", world.manager.memberId()),
            tuple("MISSION_FLIGHT_EDIT_UNDONE", world.manager.memberId()),
            tuple("MISSION_FLIGHT_ENDED", world.manager.memberId()));
  }

  @Test
  void anEditJobIsAuditedForTheMemberWhoAskedForIt() {
    MemberFlight flight = start(world.pilot);

    assertThat(as(world.pilot, () -> world.ended(world.pilot, edit(flight))).status())
        .isEqualTo(RouteJobStatus.COMPLETED);

    assertThat(world.audited())
        .last()
        .returns("MISSION_FLIGHT_EDIT_APPLIED", row -> row.type())
        .returns(world.pilot.memberId(), row -> row.actor());
  }

  @Test
  void anEditByARoleAloneIsAuditedForTheMemberWhoHeldIt() {
    MemberFlight flight = start(world.pilot);

    RouteJobStatus ended =
        as(
                world.reader,
                () -> world.ended(world.reader, edit(flight)),
                Roles.KRT_MEMBER,
                Roles.ADMIN)
            .status();

    assertThat(ended).isEqualTo(RouteJobStatus.COMPLETED);
    assertThat(world.audited())
        .last()
        .returns("MISSION_FLIGHT_EDIT_APPLIED", row -> row.type())
        .returns(world.reader.memberId(), row -> row.actor());
  }

  @Test
  void aNewPlanOfTheMissionRouteLeavesTheRunningFlight() {
    MemberFlight before = start(world.pilot);

    writeBack(
        world.manager,
        new MissionRouteContentRequest(
            new RouteBase(
                as(world.manager, () -> world.ended(world.manager, world.newRouteOverB())).id(), 0),
            0L,
            null,
            null));

    MemberFlight after = as(world.pilot, () -> flights.show(world.missionId, world.routeId));
    assertThat(after.routeCounter()).isEqualTo(before.routeCounter());
    assertThat(after.route().stops())
        .extracting(stop -> stop.terminalId())
        .containsExactly(world.market.a, world.market.c, world.market.a);
    assertThat(step(world.pilot, before).step()).isEqualTo(1);
    MissionRouteContentRequest stale =
        new MissionRouteContentRequest(
            new RouteBase(null, null, after.id(), after.routeCounter()), 0L, null, null);
    assertThatThrownBy(() -> writeBack(world.manager, stale))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  @Test
  void theEndOfTheMissionEndsTheFlight() {
    start(world.pilot);

    as(
        world.manager,
        () -> {
          new TransactionTemplate(transactions)
              .executeWithoutResult(_ -> missionEnd.missionEnded(world.missionId));
          return true;
        });

    assertThat(as(world.reader, () -> flights.ended(world.missionId, world.routeId)))
        .singleElement()
        .returns(FlightOutcome.ABANDONED, line -> line.outcome());
    assertThat(world.audited().getLast().details()).contains("MISSION_ENDED");
  }

  @Test
  void aStartJustBeforeTheEndOfTheMissionLeavesNoFlight() {
    List<Object> answers = held(startOrRefusal(), endOfMission());

    assertThat(answers.getFirst()).isInstanceOf(UUID.class);
    assertThat(running()).isZero();
    assertThat(world.audited())
        .extracting("type")
        .containsExactly("MISSION_FLIGHT_STARTED", "MISSION_FLIGHT_ENDED");
  }

  @Test
  void aStartJustAfterTheEndOfTheMissionIsRefused() {
    List<Object> answers = held(endOfMission(), startOrRefusal());

    assertThat(answers.getLast()).isEqualTo(TradeRouteProblemCode.TRADE_ROUTE_MISSION_FINISHED);
    assertThat(running()).isZero();
  }

  @Test
  void aCompletedMissionStartsNoFlight() {
    jdbc.update("UPDATE mission SET status = 'COMPLETED' WHERE id = ?", world.missionId);

    answers(TradeRouteProblemCode.TRADE_ROUTE_MISSION_FINISHED, () -> start(world.manager));
  }

  @Test
  void aFlownRouteStaysInTheMission() {
    MemberFlight flight = start(world.pilot);

    answers(TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_RUNNING, this::remove);
    abandon(world.manager, flight);
    remove();

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM trade_route_flight_history WHERE mission_route_id = ?",
                Long.class,
                world.routeId))
        .isZero();
  }

  @Test
  void aManagerWritesTheFlownRouteBack() {
    MemberFlight started = start(world.pilot);
    as(world.pilot, () -> world.ended(world.pilot, edit(started)));
    MemberFlight flight = as(world.pilot, () -> flights.show(world.missionId, world.routeId));
    MissionRouteContentRequest request =
        new MissionRouteContentRequest(
            new RouteBase(null, null, flight.id(), flight.routeCounter()), 0L, null, null);

    refused(() -> writeBack(world.pilot, request));
    writeBack(world.manager, request);

    assertThat(
            jdbc.queryForObject(
                "SELECT route::text FROM trade_route_mission WHERE id = ?",
                String.class,
                world.routeId))
        .contains(world.market.b.toString());
  }

  @Test
  void theMissionRouteTakesThePlanAndNotWhatWasBought() {
    MemberFlight flight = start(world.pilot);
    FlightLoadingJob bought = flight.loadingJobs().getFirst();
    MemberFlight deviating =
        as(
            world.pilot,
            () ->
                progress.tick(
                    on(world.pilot),
                    flight.id(),
                    bought.id(),
                    new FlightTickRequest(true, 60, new BigDecimal("97.25"), bought.version())));
    assertThat(deviating.route().lots())
        .filteredOn(lot -> world.market.ore.equals(lot.commodityId()))
        .singleElement()
        .satisfies(lot -> assertThat(lot.scu()).isEqualTo(60))
        .satisfies(lot -> assertThat(lot.purchasePrice()).isEqualByComparingTo("97.25"));

    writeBack(world.manager, contentOf(deviating));

    assertThat(stored("{lots,0,scuPerShip,0}")).isEqualByComparingTo("100");
    assertThat(stored("{lots,0,purchasePrice}")).isEqualByComparingTo("100");
  }

  @Test
  void aFlightThatChangesWhileItsRouteIsPlannedReplacesNoMissionRoute() {
    MemberFlight flight = start(world.pilot);
    MissionRouteService slow =
        WhilePlanned.service(
            context,
            MissionRouteService.class,
            () -> as(world.manager, () -> world.ended(world.manager, edit(flight))));

    assertThatThrownBy(() ->
            as(
                world.manager,
                () -> {
                  slow.replaceContent(
                      world.manager, world.missionId, world.routeId, contentOf(flight));
                  return true;
                }))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);

    assertThat(
            jdbc.queryForObject(
                "SELECT content_version FROM trade_route_mission WHERE id = ?",
                Long.class,
                world.routeId))
        .isZero();
  }

  private BigDecimal stored(String path) {
    return jdbc.queryForObject(
        "SELECT (route #>> ?::text[])::numeric FROM trade_route_mission WHERE id = ?",
        BigDecimal.class,
        path,
        world.routeId);
  }

  private static MissionRouteContentRequest contentOf(MemberFlight flight) {
    return new MissionRouteContentRequest(
        new RouteBase(null, null, flight.id(), flight.routeCounter()), 0L, null, null);
  }

  private MemberFlight start(JobOwner member) {
    return start(member, UUID.randomUUID());
  }

  private MemberFlight start(JobOwner member, UUID startId) {
    return as(member, () -> flights.start(member, world.missionId, world.routeId, startId));
  }

  private Callable<UUID> startOf(JobOwner member) {
    return () -> start(member).id();
  }

  private List<Object> held(Callable<Object> first, Callable<Object> second) {
    return new HeldRows(context).holding(List.of(first, second), ROUTE, world.routeId);
  }

  private Callable<Object> startOrRefusal() {
    return () -> {
      try {
        return start(world.pilot).id();
      } catch (TradeRouteProblemException refusal) {
        return refusal.getProblemCode();
      }
    };
  }

  /** Completes the mission the way its editor does: the status first, then its flights. */
  private Callable<Object> endOfMission() {
    return () ->
        as(
            world.manager,
            () ->
                new TransactionTemplate(transactions)
                    .execute(_ -> {
                      jdbc.update(
                          "UPDATE mission SET status = 'COMPLETED' WHERE id = ?", world.missionId);
                      missionEnd.missionEnded(world.missionId);
                      return world.missionId;
                    }));
  }

  private long running() {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT count(*) FROM trade_route_flight WHERE mission_route_id = ?",
            Long.class,
            world.routeId));
  }

  private static FlightWriter on(JobOwner member) {
    return new FlightWriter(member, FlightDevice.PHONE);
  }

  private MemberFlight step(JobOwner member, MemberFlight flight) {
    return as(
        member,
        () ->
            progress.step(
                on(member),
                flight.id(),
                new FlightStepRequest(flight.step(), flight.step() + 1, flight.stepCounter())));
  }

  private MemberFlight tick(JobOwner member, MemberFlight flight, FlightLoadingJob job) {
    return as(
        member,
        () ->
            progress.tick(
                on(member),
                flight.id(),
                job.id(),
                new FlightTickRequest(true, null, null, job.version())));
  }

  private MemberFlight mark(JobOwner member, MemberFlight flight, int remaining) {
    RouteMark mark = new RouteMark(world.market.c, world.market.gas, TradeSide.SALE, remaining);
    return as(
        member,
        () ->
            changes.mark(
                on(member),
                flight.id(),
                new FlightMarksRequest(List.of(mark), flight.routeCounter())));
  }

  private MemberFlight redo(JobOwner member, MemberFlight flight) {
    return as(member, () -> changes.redo(on(member), flight.id(), flight.routeCounter()));
  }

  private UUID finish(JobOwner member, MemberFlight flight) {
    return as(member, () -> ending.finish(member, flight.id(), flight.routeCounter()));
  }

  private UUID abandon(JobOwner member, MemberFlight flight) {
    return as(member, () -> ending.abandon(member, flight.id(), flight.routeCounter()));
  }

  private void writeBack(JobOwner member, MissionRouteContentRequest request) {
    as(
        member,
        () -> {
          routes.replaceContent(member, world.missionId, world.routeId, request);
          return true;
        });
  }

  private void remove() {
    as(
        world.manager,
        () -> {
          routes.remove(world.missionId, world.routeId, 1L);
          return true;
        });
  }

  /** Plans one more stop into the rest of the flight. */
  private RouteEdit edit(MemberFlight flight) {
    return new RouteEdit(
        new RouteBase(null, null, flight.id(), flight.routeCounter()),
        null,
        MissionFlightWorld.stops(world.market.a, world.market.b, world.market.c),
        null,
        null);
  }

  private static void refused(@NotNull ThrowingCallable call) {
    assertThatThrownBy(call).isInstanceOf(AccessDeniedException.class);
  }

  private static void answers(@NotNull TradeRouteProblemCode code, @NotNull ThrowingCallable call) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            problem -> assertThat(problem.getProblemCode()).isEqualTo(code));
  }
}
