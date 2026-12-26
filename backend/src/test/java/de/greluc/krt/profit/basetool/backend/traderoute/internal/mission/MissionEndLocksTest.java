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

import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionService;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.HeldRows;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightLoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightTickRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnding;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightProgress;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightWriter;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * The end of a mission whose routes are flown beside the end of an account that ticked in them:
 * neither waits for the other in a circle (REQ-TRADE-137, REQ-SEC-046).
 */
@SpringBootTest
class MissionEndLocksTest {

  private static final String FLIGHT = "SELECT id FROM trade_route_flight WHERE id = ? FOR UPDATE";
  private static final String DONE = "done";

  @Autowired private ApplicationContext context;
  @Autowired private MissionFlights flights;
  @Autowired private MissionRouteService routes;
  @Autowired private MissionService missions;
  @Autowired private FlightProgress progress;
  @Autowired private FlightEnding ending;
  @Autowired private UserAccountMergeService merges;
  @Autowired private RoleRepository roles;
  @Autowired private JdbcTemplate jdbc;
  @MockitoBean private KeycloakService keycloakService;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private MissionFlightWorld world;
  private UUID surviving;
  private UUID admin;

  @BeforeEach
  void setUp() {
    world = new MissionFlightWorld(context, committed);
    HangarFixtures accounts =
        HangarFixtures.of(context).withTag("Ends" + UUID.randomUUID()).withCommitted(committed);
    surviving = accounts.user("surviving", HangarFixtures.RANKED_OUTSIDE_KEYCLOAK).getId();
    admin =
        accounts
            .user("admin", user -> user.addRole(roles.findByCode(Roles.ADMIN).orElseThrow()))
            .getId();
  }

  @AfterEach
  void forgetTheAudit() {
    world.close();
  }

  @Test
  void aMissionEndsItsFlightsInTheOrderInWhichAMergeLocksThem() {
    UUID other = secondRoute();
    boolean isFirst = world.routeId.toString().compareTo(other.toString()) < 0;
    UUID firstRoute = isFirst ? world.routeId : other;
    UUID secondRoute = isFirst ? other : world.routeId;
    MemberFlight first = started(firstRoute);
    MemberFlight second = started(secondRoute);
    while (first.id().toString().compareTo(second.id().toString()) < 0) {
      UUID replaced = second.id();
      long counter = second.routeCounter();
      as(world.manager, () -> ending.abandon(world.manager, replaced, counter));
      second = started(secondRoute);
    }
    tick(first);
    tick(second);

    assertThat(together(second.id(), merging(), completing())).containsExactly(DONE, DONE);
    assertThat(running()).isZero();
  }

  /** Lets the first call wait for the flight before the second one starts. */
  @NotNull
  private List<String> together(
      @NotNull UUID flight, @NotNull Callable<String> first, @NotNull Callable<String> second) {
    return new HeldRows(context).holding(List.of(first, second), FLIGHT, flight);
  }

  @NotNull
  private Callable<String> merging() {
    return () -> {
      merges.merge(world.pilot.memberId(), surviving, admin);
      return DONE;
    };
  }

  @NotNull
  private Callable<String> completing() {
    return () ->
        as(
            world.manager,
            () -> {
              missions.updateCoreSection(
                  world.missionId, "Flight", null, null, "COMPLETED", null, null, 0L);
              return DONE;
            });
  }

  @NotNull
  private UUID secondRoute() {
    return as(
        world.manager,
        () ->
            routes.add(
                world.manager,
                world.missionId,
                new MissionRouteCreateRequest(
                    1L,
                    new RouteBase(world.ended(world.manager, world.newRoute()).id(), 0),
                    null,
                    null,
                    null,
                    List.of(world.unitId),
                    "Haul back",
                    null,
                    null)));
  }

  @NotNull
  private MemberFlight started(@NotNull UUID routeId) {
    return as(world.pilot, () -> flights.start(world.pilot, world.missionId, routeId));
  }

  private void tick(@NotNull MemberFlight flight) {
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

  private int running() {
    Integer count =
        jdbc.queryForObject(
            "SELECT count(*) FROM trade_route_flight f"
                + " JOIN trade_route_mission r ON r.id = f.mission_route_id WHERE r.mission_id = ?",
            Integer.class,
            world.missionId);
    return count == null ? 0 : count;
  }
}
