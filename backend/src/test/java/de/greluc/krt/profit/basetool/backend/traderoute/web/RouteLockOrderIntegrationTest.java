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

package de.greluc.krt.profit.basetool.backend.traderoute.web;

import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.MembershipRole;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserDeletionService;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserDeletionService.KeycloakPresenceCheck;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * Two transactions that write the same routes wait for each other and never in a circle: an edit
 * against the merge and the deletion of its author's account (REQ-TRADE-170), and the edits of a
 * mission's routes against its order (REQ-TRADE-098) and its end (REQ-TRADE-197). Writes commit.
 */
@SpringBootTest
class RouteLockOrderIntegrationTest {

  private static final String ENABLED = "traderoutes.enabled";
  private static final String ROUTES = "/api/v1/trade-routes/";
  private static final String LABEL = "{\"name\":\"Renamed\",\"labelVersion\":0}";
  private static final long TIMEOUT_SECONDS = 30;

  @Autowired private WebApplicationContext context;
  @Autowired private SystemSettings settings;
  @Autowired private RouteJobs jobs;
  @Autowired private SquadronRepository squadrons;
  @Autowired private OrgUnitMembershipRepository memberships;
  @Autowired private MissionRepository missions;
  @Autowired private RoleRepository roles;
  @Autowired private UserAccountMergeService accountMerge;
  @Autowired private UserDeletionService deletion;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;

  /** Removes the accounts, the unit and the mission with their routes. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private final ExecutorService pool = Executors.newFixedThreadPool(2);
  private final RandomRoutes made = new RandomRoutes();
  private String enabledBefore;
  private MockMvc mockMvc;
  private User member;
  private User admin;
  private User kept;
  private OrgUnit unit;

  @BeforeEach
  void setUp() {
    enabledBefore = settings.getSettingValue(ENABLED).orElse("false");
    settings.putSettingValue(ENABLED, "true");
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    HangarFixtures accounts =
        HangarFixtures.of(context).withTag("RouteLocks").withCommitted(committed);
    kept = accounts.user("kept", HangarFixtures.RANKED_OUTSIDE_KEYCLOAK);
    admin =
        accounts.user("admin", user -> user.addRole(roles.findByCode(Roles.ADMIN).orElseThrow()));
    member =
        accounts.user(
            "member",
            HangarFixtures.RANKED_OUTSIDE_KEYCLOAK.andThen(
                user -> user.addRole(roles.findByCode(Roles.KRT_MEMBER).orElseThrow())));
    String tag = UUID.randomUUID().toString().substring(0, 8);
    unit = OrgUnitFixtures.persistedSquadron(squadrons, "Locks " + tag, "L" + tag, null);
    committed.orgUnit(unit.getId());
    transactions.executeWithoutResult(_ ->
        OrgUnitFixtures.persistedMembership(memberships, member, unit.getId())
            .setRole(MembershipRole.MEMBER));
  }

  @AfterEach
  void tearDown() {
    pool.shutdownNow();
    settings.putSettingValue(ENABLED, enabledBefore);
    jdbc.update("DELETE FROM erased_account WHERE id = ?", member.getId());
  }

  @ParameterizedTest
  @EnumSource
  void anEditAndTheMergeOfItsAuthorBothComplete(Edited edited) throws Exception {
    UUID route = stored(edited);

    crossing(
        () -> lockRow(edited.kind.table, route),
        () -> edit(edited, route),
        () -> accountMerge.merge(member.getId(), kept.getId(), admin.getId()));
  }

  @ParameterizedTest
  @EnumSource
  void anEditAndTheDeletionOfItsAuthorBothComplete(Edited edited) throws Exception {
    UUID route = stored(edited);

    crossing(
        () -> lockRow(edited.kind.table, route),
        () -> edit(edited, route),
        () -> {
          deletion.deleteUser(
              member.getId(), KeycloakPresenceCheck.WAIVED_CALLER_REMOVES_THE_KEYCLOAK_USER);
          return null;
        });
  }

  @Test
  void aReorderWaitsForAContentUpdateAndBothSucceed() throws Exception {
    String path = missionPath();
    UUID first = pulledIn(path, 0);
    UUID second = pulledIn(path, 1);

    crossing(
        () -> replaceContent(path, first),
        () -> {},
        () ->
            perform(
                    put(path + "/order"),
                    "{\"routeIds\":[\"%s\",\"%s\"],\"routesVersion\":2}".formatted(second, first))
                .andExpect(status().isOk()));
  }

  @Test
  void aRemovalWaitsForAContentUpdateOfALaterRouteAndBothSucceed() throws Exception {
    String path = missionPath();
    UUID first = pulledIn(path, 0);
    UUID second = pulledIn(path, 1);

    crossing(
        () -> replaceContent(path, second),
        () -> {},
        () ->
            perform(delete(path + "/" + first).param("routesVersion", "2"), "")
                .andExpect(status().isOk()));
    perform(get(path), "").andExpect(jsonPath("$.routes[0].contentVersion").value(1));
  }

  @Test
  void aPlanIsNotStoredForAMissionThatEndsMeanwhile() throws Exception {
    String path = missionPath();
    UUID route = pulledIn(path, 0);
    String plan = "{\"source\":%s,\"contentVersion\":0}".formatted(computed());

    crossing(
        () -> end(path),
        () -> {},
        () -> refused(perform(put(path + "/" + route + "/content"), plan)));
    perform(get(path), "").andExpect(jsonPath("$.routes[0].contentVersion").value(0));
  }

  @Test
  void aRouteIsNotAddedToAMissionThatEndsMeanwhile() throws Exception {
    String path = missionPath();
    String route = "{\"source\":%s,\"name\":\"Ore\",\"routesVersion\":0}".formatted(computed());

    crossing(() -> end(path), () -> {}, () -> refused(perform(post(path), route)));
    perform(get(path), "").andExpect(jsonPath("$.routes").isEmpty());
  }

  /** Completes the mission of an address in the running transaction. */
  private void end(String path) {
    jdbc.update(
        "UPDATE mission SET status = 'COMPLETED' WHERE id = ?",
        UUID.fromString(path.split("/")[4]));
  }

  private static ResultActions refused(ResultActions answer) throws Exception {
    return answer
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_MISSION_FINISHED"));
  }

  /**
   * Runs two transactions so that the second one waits for the first before that one goes on.
   *
   * @param begins the first part of the first transaction, which takes its locks
   * @param goesOn the rest of it, run once the second transaction waits
   * @param second the second transaction
   */
  private void crossing(Step begins, Step goesOn, Callable<?> second) throws Exception {
    CountDownLatch held = new CountDownLatch(1);
    Future<?> first =
        pool.submit(() ->
            transactions.executeWithoutResult(_ -> {
              run(begins);
              held.countDown();
              awaitAWaitingTransaction();
              run(goesOn);
            }));
    if (!held.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
      first.get(1, TimeUnit.SECONDS);
    }
    Future<?> other = pool.submit(second);

    first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    other.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
  }

  private static void run(Step step) {
    try {
      step.run();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private void awaitAWaitingTransaction() {
    await("No transaction ever waited for a row")
        .pollDelay(Duration.ZERO)
        .atMost(Duration.ofSeconds(TIMEOUT_SECONDS))
        .until(
            () ->
                jdbc.queryForObject(
                    "SELECT count(*) FROM pg_locks"
                        + " WHERE locktype IN ('transactionid', 'tuple') AND NOT granted",
                    Integer.class),
            waiting -> waiting != null && waiting > 0);
  }

  private void lockRow(String table, UUID id) {
    jdbc.queryForObject("SELECT id FROM " + table + " WHERE id = ? FOR UPDATE", UUID.class, id);
  }

  private UUID stored(Edited edited) throws Exception {
    String unitPart =
        edited.kind == Kind.UNIT ? "\"owningOrgUnitId\":\"" + unit.getId() + "\"," : "";
    return id(
        perform(
                post(ROUTES + edited.kind.path),
                "{%s\"name\":\"Ore\",\"source\":%s}".formatted(unitPart, computed()))
            .andExpect(status().isCreated()),
        "$.id");
  }

  private void edit(Edited edited, UUID route) throws Exception {
    String path = ROUTES + edited.kind.path;
    switch (edited) {
      case SAVED_LABEL, UNIT_LABEL ->
          perform(put(path + "/" + route + "/label"), LABEL).andExpect(status().isOk());
      case SAVED_CONTENT, UNIT_CONTENT -> replaceContent(path, route);
      case SAVED_DELETE, UNIT_DELETE ->
          perform(delete(path + "/" + route).param("contentVersion", "0"), "")
              .andExpect(status().isNoContent());
      case SHARED_REVOKE ->
          perform(delete(path + "/" + route), "").andExpect(status().isNoContent());
      case null -> throw new IllegalArgumentException("No edit");
    }
  }

  private String missionPath() {
    Mission mission = new Mission();
    mission.setName("Haul " + UUID.randomUUID());
    mission.setStatus("PLANNED");
    mission.setIsInternal(false);
    mission.addManager(member);
    UUID id = committed.mission(missions.saveAndFlush(mission).getId());
    return "/api/v1/missions/" + id + "/trade-routes";
  }

  private UUID pulledIn(String path, int position) throws Exception {
    return id(
        perform(
                post(path),
                "{\"source\":%s,\"name\":\"Ore\",\"routesVersion\":%d}"
                    .formatted(computed(), position))
            .andExpect(status().isCreated()),
        "$.routes[" + position + "].id");
  }

  private void replaceContent(String path, UUID route) throws Exception {
    perform(
            put(path + "/" + route + "/content"),
            "{\"source\":%s,\"contentVersion\":0}".formatted(computed()))
        .andExpect(status().isOk());
  }

  private String computed() {
    return "{\"jobId\":\"%s\",\"routeIndex\":0}"
        .formatted(
            JobsForSaving.ended(
                    jobs, new JobOwner(member.getId(), RouteJobChannel.WEB), made.route())
                .jobId());
  }

  private static UUID id(ResultActions answer, String field) throws Exception {
    return UUID.fromString(
        JsonPath.read(answer.andReturn().getResponse().getContentAsString(), field));
  }

  private ResultActions perform(MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mockMvc.perform(
        request
            .with(
                jwt()
                    .jwt(token -> token.subject(member.getId().toString()))
                    .authorities(new SimpleGrantedAuthority(Roles.authority(Roles.KRT_MEMBER))))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  /** What the author does with a route, by its kind. */
  @RequiredArgsConstructor
  private enum Edited {
    SAVED_LABEL(Kind.SAVED),
    SAVED_CONTENT(Kind.SAVED),
    SAVED_DELETE(Kind.SAVED),
    SHARED_REVOKE(Kind.SHARED),
    UNIT_LABEL(Kind.UNIT),
    UNIT_CONTENT(Kind.UNIT),
    UNIT_DELETE(Kind.UNIT);

    private final Kind kind;
  }

  /** A kind of route a member's account holds, with its address and its table. */
  @RequiredArgsConstructor
  private enum Kind {
    SAVED("saved", "trade_route_saved"),
    SHARED("shared", "trade_route_shared"),
    UNIT("unit", "trade_route_unit");

    private final String path;
    private final String table;
  }

  /** A part of a transaction. */
  @FunctionalInterface
  private interface Step {

    void run() throws Exception;
  }
}
