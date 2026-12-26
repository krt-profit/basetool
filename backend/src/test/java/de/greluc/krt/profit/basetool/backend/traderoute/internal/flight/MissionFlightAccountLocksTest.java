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

import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserDeletionService;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.HeldRows;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightLoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightTickRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionFlightWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionFlights;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * The first loading job a member ticks in a mission flight beside the end of their account, which
 * finds no tick of theirs to lock (REQ-TRADE-137, REQ-SEC-046).
 */
@SpringBootTest
class MissionFlightAccountLocksTest {

  private static final String ACCOUNT = "SELECT id FROM app_user WHERE id = ? FOR UPDATE";
  private static final String DONE = "done";
  private static final String[] BY_ROLE = {Roles.KRT_MEMBER, Roles.ADMIN};

  @Autowired private ApplicationContext context;
  @Autowired private MissionFlights flights;
  @Autowired private FlightProgress progress;
  @Autowired private UserAccountMergeService merges;
  @Autowired private UserDeletionService deletions;
  @Autowired private RoleRepository roles;
  @Autowired private JdbcTemplate jdbc;
  @MockitoBean private KeycloakService keycloakService;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private MissionFlightWorld world;
  private MemberFlight flight;
  private UUID surviving;
  private UUID admin;

  @BeforeEach
  void setUp() {
    world = new MissionFlightWorld(context, committed);
    flight =
        as(
            world.pilot,
            () -> flights.start(world.pilot, world.missionId, world.routeId, UUID.randomUUID()));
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
  void aTickThatWaitedForTheMergeIsRefused() {
    List<String> ends =
        together(world.pilot, merging(world.pilot), ticking(world.pilot, Roles.KRT_MEMBER));

    assertThat(ends).containsExactly(DONE, AccessDeniedException.class.getSimpleName());
    assertThat(shownTick())
        .returns(null, FlightLoadingJob::actualScu)
        .returns(null, FlightLoadingJob::tickedBy);
    assertThat(world.audited()).extracting("type").containsExactly("MISSION_FLIGHT_STARTED");
  }

  @Test
  void aTickTheMergeWaitedForMovesToTheSurvivingAccount() {
    List<String> ends =
        together(world.pilot, ticking(world.pilot, Roles.KRT_MEMBER), merging(world.pilot));

    assertThat(ends).containsExactly(DONE, DONE);
    assertThat(shownTick().tickedBy()).returns(surviving, member -> member.id());
  }

  @Test
  void aTickThatWaitedForTheDeletionIsRefused() {
    jdbc.update("UPDATE app_user SET in_keycloak = false WHERE id = ?", world.pilot.memberId());

    List<String> ends =
        together(
            world.pilot,
            () -> {
              deletions.deleteUser(world.pilot.memberId());
              return DONE;
            },
            ticking(world.pilot, Roles.KRT_MEMBER));

    assertThat(ends).containsExactly(DONE, DataIntegrityViolationException.class.getSimpleName());
    assertThat(shownTick()).returns(null, FlightLoadingJob::actualScu);
  }

  @Test
  void aTickByRoleAfterTheMergeKeepsTheAccountThatHoldsTheRole() {
    List<String> ends =
        together(world.reader, merging(world.reader), ticking(world.reader, BY_ROLE));

    assertThat(ends).containsExactly(DONE, DONE);
    assertThat(shownTick().tickedBy()).returns(world.reader.memberId(), member -> member.id());
  }

  /** Lets the first call wait for the member's account row before the second one starts. */
  @NotNull
  private List<String> together(
      @NotNull JobOwner member, @NotNull Callable<String> first, @NotNull Callable<String> second) {
    return new HeldRows(context).holding(List.of(first, second), ACCOUNT, member.memberId());
  }

  @NotNull
  private Callable<String> merging(@NotNull JobOwner source) {
    return () -> {
      merges.merge(source.memberId(), surviving, admin);
      return DONE;
    };
  }

  @NotNull
  private Callable<String> ticking(@NotNull JobOwner member, @NotNull String... signedInWith) {
    FlightLoadingJob job = flight.loadingJobs().getFirst();
    FlightTickRequest request = new FlightTickRequest(true, null, null, job.version());
    return () -> {
      try {
        as(
            member,
            () -> progress.tick(FlightWriter.of(member), flight.id(), job.id(), request),
            signedInWith);
        return DONE;
      } catch (AccessDeniedException | DataIntegrityViolationException refusal) {
        return refusal.getClass().getSimpleName();
      }
    };
  }

  @NotNull
  private FlightLoadingJob shownTick() {
    return as(world.manager, () -> flights.show(world.missionId, world.routeId))
        .loadingJobs()
        .getFirst();
  }
}
