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
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryLine;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOutcome;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The flights of two accounts that become one (REQ-SEC-046, REQ-TRADE-135). */
@SpringBootTest
class FlightUserReassignmentTest {

  @Autowired private ApplicationContext context;
  @Autowired private FlightUserReassignment reassignment;
  @Autowired private FlightChanges changes;
  @Autowired private FlightHistory history;
  @Autowired private FlightEnding ending;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private PlatformTransactionManager transactions;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private FlightWorld emptied;
  private MemberFlight flight;

  @BeforeEach
  void setUp() {
    emptied = new FlightWorld(context, committed);
    flight = emptied.flying(emptied.market.a, emptied.market.c);
  }

  @Test
  void aFlightFollowsItsMember() {
    UUID surviving = emptied.hangar.member("surviving").getId();

    merge(surviving);

    assertThat(changes.show(surviving).id()).isEqualTo(flight.id());
    assertThat(history.list(surviving)).isEmpty();
  }

  @Test
  void theSurvivingAccountKeepsItsOwnFlight_andTheOtherOneEnds() {
    FlightWorld surviving = new FlightWorld(context, committed);
    MemberFlight kept = surviving.flying(surviving.market.a, surviving.market.b);

    merge(surviving.member());

    assertThat(changes.show(surviving.member()).id()).isEqualTo(kept.id());
    assertThat(history.list(surviving.member()))
        .singleElement()
        .returns(FlightOutcome.ABANDONED, FlightHistoryLine::outcome)
        .returns(flight.route().title(), FlightHistoryLine::title);
    assertThat(history.list(emptied.member())).isEmpty();
  }

  @Test
  void twoAccountsThatUsedTheSameStartIdsStillBecomeOne() {
    FlightWorld surviving = new FlightWorld(context, committed);
    ending.abandon(emptied.owner, flight.id(), flight.routeCounter());
    UUID both = UUID.randomUUID();
    UUID crossed = UUID.randomUUID();
    flownBy(surviving, both);
    flownBy(emptied, both);
    flownBy(surviving, crossed);
    MemberFlight running = emptied.launch(crossed, job(emptied), null);

    merge(surviving.member());

    ending.abandon(surviving.owner, running.id(), running.routeCounter());
    assertThat(history.list(surviving.member())).hasSize(5);
    assertThat(history.list(emptied.member())).isEmpty();
    for (UUID used : List.of(both, crossed)) {
      assertThatExceptionOfType(TradeRouteProblemException.class)
          .isThrownBy(() -> surviving.launch(used, job(surviving), null))
          .returns(
              TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_START_USED,
              TradeRouteProblemException::getProblemCode);
    }
  }

  private void flownBy(FlightWorld world, UUID startId) {
    MemberFlight ended = world.launch(startId, job(world), null);
    ending.abandon(world.owner, ended.id(), ended.routeCounter());
  }

  private static UUID job(FlightWorld world) {
    return world.planned(world.request(null), world.market.a, world.market.b).id();
  }

  @Test
  void theSurvivingAccountKeepsNoMoreEndedFlightsThanAnyMember() {
    FlightWorld surviving = new FlightWorld(context, committed);
    MemberFlight last = surviving.flying(surviving.market.a, surviving.market.b);
    ending.abandon(surviving.owner, last.id(), last.routeCounter());
    ending.abandon(emptied.owner, flight.id(), flight.routeCounter());
    for (UUID member : List.of(surviving.member(), emptied.member())) {
      jdbc.update(
          """
          INSERT INTO trade_route_flight_history (id, user_id, source_kind, outcome, stop_reached,
            stop_count, ship_count, title, earned_profit, planned_profit, ended_at, request, ships,
            route, loading_jobs, data_version)
          SELECT gen_random_uuid(), user_id, source_kind, outcome, stop_reached, stop_count,
            ship_count, title, earned_profit, planned_profit, ended_at - n * interval '1 day',
            request, ships, route, loading_jobs, data_version
          FROM trade_route_flight_history, generate_series(1, 60) n WHERE user_id = ?
          """,
          member);
    }

    merge(surviving.member());

    assertThat(history.list(surviving.member())).hasSize(FlightEnding.MOST_KEPT);
  }

  private void merge(UUID surviving) {
    new TransactionTemplate(transactions)
        .executeWithoutResult(_ -> reassignment.reassign(emptied.member(), surviving));
  }
}
