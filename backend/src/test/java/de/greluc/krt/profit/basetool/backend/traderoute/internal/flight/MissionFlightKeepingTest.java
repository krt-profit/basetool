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

import static de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionFlightWorld.as;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryLine;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightLoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOutcome;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightTickRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionFlightWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionFlights;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** What the cleanup and the end of an account do to a mission flight (REQ-TRADE-137, -154). */
@SpringBootTest
class MissionFlightKeepingTest {

  @Autowired private ApplicationContext context;
  @Autowired private MissionFlights flights;
  @Autowired private FlightProgress progress;
  @Autowired private FlightCleanup cleanup;
  @Autowired private FlightUserReassignment reassignment;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private PlatformTransactionManager transactions;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private MissionFlightWorld world;
  private MemberFlight flight;

  @BeforeEach
  void setUp() {
    world = new MissionFlightWorld(context, committed);
    flight =
        as(
            world.pilot,
            () -> flights.start(world.pilot, world.missionId, world.routeId, UUID.randomUUID()));
  }

  @AfterEach
  void forgetTheAudit() {
    world.close();
  }

  @Test
  void anUntouchedFlightExpiresBySystem_andItsEntryOutlivesTheMembersHistory() {
    jdbc.update(
        "UPDATE trade_route_flight SET last_write_at = now() - interval '30 days' WHERE id = ?",
        flight.id());

    cleanup.run();
    jdbc.update(
        """
        UPDATE trade_route_flight_history SET ended_at = now() - interval '400 days'
        WHERE mission_route_id = ?
        """,
        world.routeId);
    cleanup.run();

    assertThat(as(world.reader, () -> flights.ended(world.missionId, world.routeId)))
        .singleElement()
        .returns(FlightOutcome.EXPIRED, FlightHistoryLine::outcome);
    assertThat(world.audited().getLast())
        .returns("MISSION_FLIGHT_ENDED", row -> row.type())
        .returns(null, row -> row.actor());
  }

  @Test
  void aDeletedAccountLeavesItsTicksWithoutAName() {
    tick();

    jdbc.update(
        "DELETE FROM mission_crew WHERE mission_participant_id IN"
            + " (SELECT id FROM mission_participant WHERE user_id = ?)",
        world.pilot.memberId());
    jdbc.update("DELETE FROM mission_participant WHERE user_id = ?", world.pilot.memberId());
    jdbc.update("DELETE FROM user_roles WHERE user_id = ?", world.pilot.memberId());
    jdbc.update("DELETE FROM app_user WHERE id = ?", world.pilot.memberId());

    assertThat(shownTick())
        .returns(null, FlightLoadingJob::tickedBy)
        .returns(100, FlightLoadingJob::actualScu);
  }

  @Test
  void aMergedAccountHandsItsTicksOver() {
    UUID surviving =
        HangarFixtures.of(context)
            .withTag("Merge" + UUID.randomUUID())
            .withCommitted(committed)
            .member("surviving")
            .getId();
    tick();

    new TransactionTemplate(transactions)
        .executeWithoutResult(_ -> reassignment.reassign(world.pilot.memberId(), surviving));

    assertThat(shownTick().tickedBy()).returns(surviving, member -> member.id());
  }

  private void tick() {
    FlightLoadingJob job = flight.loadingJobs().getFirst();
    as(
        world.pilot,
        () ->
            progress.tick(
                FlightWriter.of(world.pilot),
                flight.id(),
                job.id(),
                new FlightTickRequest(true, null, null, job.version())));
  }

  private FlightLoadingJob shownTick() {
    return as(world.reader, () -> flights.show(world.missionId, world.routeId))
        .loadingJobs()
        .getFirst();
  }
}
