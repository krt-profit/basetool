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
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HeldRows;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryLine;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOrigin;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOutcome;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/** A request that starts a flight lands once, however late and however often (REQ-TRADE-135). */
@SpringBootTest
class FlightStartIdTest {

  private static final String ACCOUNT = "SELECT id FROM app_user WHERE id = ? FOR UPDATE";
  private static final String FLIGHT =
      "SELECT id FROM trade_route_flight WHERE user_id = ? FOR UPDATE";
  private static final String ENDED = "ended";

  @Autowired private ApplicationContext context;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private FlightChanges changes;
  @Autowired private FlightEnding ending;
  @Autowired private FlightHistory history;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private final UUID first = UUID.randomUUID();
  private final UUID second = UUID.randomUUID();
  private FlightWorld world;
  private UUID job;
  private UUID otherJob;

  @BeforeEach
  void setUp() {
    world = new FlightWorld(context, committed);
    job = world.planned(world.request(null), world.market.a, world.market.c).id();
    otherJob = world.planned(world.request(null), world.market.a, world.market.b).id();
  }

  @Test
  void aRepeatedStartAnswersTheRunningFlight_whateverRouteItNames() {
    MemberFlight flight = world.launch(first, job, null);
    MemberFlight moved = world.on(flight, 1);

    assertThat(flight.startId()).isEqualTo(first);
    assertThat(world.launch(first, job, null)).isEqualTo(moved);
    assertThat(world.launch(first, otherJob, null)).isEqualTo(moved);
    assertThat(world.launch(first, UUID.randomUUID(), null)).isEqualTo(moved);
    assertThat(world.launch(first, otherJob, flight.id())).isEqualTo(moved);
    assertThat(world.launch(first, otherJob, UUID.randomUUID())).isEqualTo(moved);
    assertThat(moved.startedFrom()).isEqualTo(new FlightOrigin(job, 0));
    assertThat(changes.show(world.member())).isEqualTo(moved);
    assertThat(history.list(world.member())).isEmpty();
  }

  @Test
  void aStartThatLandsBeforeTheNextOneIsReplacedByName() {
    MemberFlight flight = world.launch(first, job, null);

    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_RUNNING,
        () -> world.launch(second, otherJob, null));
    MemberFlight next = world.launch(second, otherJob, flight.id());

    assertThat(next.startId()).isEqualTo(second);
    assertThat(history.list(world.member()))
        .singleElement()
        .returns(FlightOutcome.ABANDONED, FlightHistoryLine::outcome);
  }

  @Test
  void aStartThatLandsWhileAnotherFlightRunsChangesNothing() {
    MemberFlight running = world.launch(second, otherJob, null);

    refuses(TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_RUNNING, () -> world.launch(first, job, null));

    assertThat(changes.show(world.member())).isEqualTo(running);
  }

  @Test
  void aStartThatLandsAfterItsFlightEndedStartsNothing() {
    abandon(world.launch(first, job, null));

    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_START_USED, () -> world.launch(first, job, null));
    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_START_USED,
        () -> world.launch(first, otherJob, null));

    assertThat(runningFlights()).isZero();
    assertThat(history.list(world.member())).hasSize(1);
  }

  @Test
  void aStartWhoseFlightEndedNeverReplacesTheNextOne() {
    abandon(world.launch(first, job, null));
    MemberFlight next = world.launch(second, otherJob, null);

    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_START_USED,
        () -> world.launch(first, job, next.id()));

    assertThat(changes.show(world.member())).isEqualTo(next);
  }

  @Test
  void theSameStartTwiceAtOnceMakesOneFlight() {
    List<String> answers = together(ACCOUNT, starting(first, job), starting(first, otherJob));

    assertThat(answers.getFirst()).isEqualTo(changes.show(world.member()).id().toString());
    assertThat(answers.getLast()).isEqualTo(answers.getFirst());
    assertThat(runningFlights()).isEqualTo(1);
  }

  @Test
  void twoStartsAtOnceMakeOneFlight_andTheOtherIsRefused() {
    List<String> answers = together(ACCOUNT, starting(first, job), starting(second, otherJob));

    assertThat(answers)
        .containsExactly(
            changes.show(world.member()).id().toString(),
            TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_RUNNING.name());
    assertThat(changes.show(world.member()).startId()).isEqualTo(first);
  }

  @Test
  void aRepeatedStartBesideTheEndOfItsFlightStartsNothing() {
    MemberFlight flight = world.launch(first, job, null);

    List<String> answers =
        together(
            FLIGHT,
            () -> {
              abandon(flight);
              return ENDED;
            },
            starting(first, job));

    assertThat(answers)
        .containsExactly(ENDED, TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_START_USED.name());
    assertThat(runningFlights()).isZero();
  }

  @Test
  void aStartIdCountsForItsMemberOnly() {
    abandon(world.launch(first, job, null));
    FlightWorld other = new FlightWorld(context, committed);
    UUID theirs = other.planned(other.request(null), other.market.a, other.market.c).id();

    assertThat(other.launch(first, theirs, null).startId()).isEqualTo(first);
  }

  @NotNull
  private List<String> together(
      @NotNull String held, @NotNull Callable<String> one, @NotNull Callable<String> other) {
    return new HeldRows(context).holding(List.of(one, other), held, world.member());
  }

  @NotNull
  private Callable<String> starting(@NotNull UUID startId, @NotNull UUID planned) {
    return () -> {
      try {
        return world.launch(startId, planned, null).id().toString();
      } catch (TradeRouteProblemException e) {
        return e.getProblemCode().name();
      }
    };
  }

  private void abandon(@NotNull MemberFlight flight) {
    ending.abandon(world.owner, flight.id(), flight.routeCounter());
  }

  private long runningFlights() {
    Long count =
        jdbc.queryForObject(
            "SELECT count(*) FROM trade_route_flight WHERE user_id = ?",
            Long.class,
            world.member());
    return count == null ? 0 : count;
  }

  private static void refuses(@NotNull TradeRouteProblemCode code, @NotNull ThrowingCallable call) {
    assertThatExceptionOfType(TradeRouteProblemException.class)
        .isThrownBy(call)
        .returns(code, TradeRouteProblemException::getProblemCode);
  }
}
