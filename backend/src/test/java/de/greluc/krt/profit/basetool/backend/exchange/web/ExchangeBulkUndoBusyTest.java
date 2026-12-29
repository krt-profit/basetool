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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyService;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * An admin's bulk undo beside a transaction that keeps a row of a member: the run gives way, tries
 * the member again and undoes nothing twice (REQ-XCH-034, REQ-LXCH-008). Writes commit.
 */
@SpringBootTest
class ExchangeBulkUndoBusyTest {

  /** Locks the client's journal entry of the member, which an undo writes last. */
  private static final String JOURNAL =
      "SELECT id FROM exchange_journal WHERE user_id = ? FOR UPDATE";

  /** A part of the statement that takes the loaner-grants lock of a hangar write. */
  private static final String GRANTS = "pg_advisory_xact_lock_shared";

  /** More than one attempt takes even on a slow machine, and less than any general bound. */
  private static final long FREE_WITHIN_SECONDS = 10;

  @Autowired private WebApplicationContext context;
  @Autowired private ProfitHierarchyService hierarchy;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private TransactionTemplate transactions;
  @Autowired private MeterRegistry meters;
  @Autowired private JdbcTemplate jdbc;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;
  private ExchangeLoadoutStage stage;
  private LockRace race;
  private UUID admin;
  private UUID member;
  private UUID ship;
  private UUID registered;

  @BeforeEach
  void setUp() throws Exception {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    HangarFixtures hangar =
        HangarFixtures.of(context).withTag("Bb" + UUID.randomUUID()).withCommitted(committed);
    admin = hangar.member("bulk-admin").getId();
    member = hangar.member("bulk-busy").getId();
    stage = new ExchangeLoadoutStage(context, committed);
    registered =
        jdbc.queryForObject(
            "SELECT id FROM exchange_client WHERE client_id = ?", UUID.class, stage.client);
    ship = stage.ship(member, false);
    stage
        .changes(
            mockMvc,
            member,
            stage.noseOp(stage.armed(member, ship, "First", stage.gun), null),
            false)
        .andExpect(jsonPath("$.applied").value(1));
    race = new LockRace(transactions, jdbc);
  }

  @AfterEach
  void tearDown() {
    race.close();
    stage.close();
    jdbc.update("DELETE FROM audit_event WHERE subject_id = ?", registered);
  }

  @Test
  void aMemberWhoseItemStaysHeld_isLeftForALaterRun_andTheHierarchyIsFreeMeanwhile()
      throws Exception {
    LockRace.Held<?> other =
        race.hold(null, () -> jdbc.queryForList(LockOrderProbe.ITEM, stage.gun));
    String busy = start();
    awaitAttemptAfter(null, "game_item");

    race.start(null, this::patchChange).get(FREE_WITHIN_SECONDS, TimeUnit.SECONDS);

    String ended = awaitEnd(busy);
    assertThat(JsonPath.<String>read(ended, "$.run.status")).isEqualTo("FAILED");
    assertThat(JsonPath.<Integer>read(ended, "$.run.membersFailed")).isEqualTo(1);
    assertThat(JsonPath.<List<String>>read(ended, "$.skipped[*].reason")).containsExactly("BUSY");
    assertThat(stage.guns(ship)).containsOnlyNulls();
    other.commit();

    String later = awaitEnd(start());

    assertThat(JsonPath.<String>read(later, "$.run.status")).isEqualTo("COMPLETED");
    assertThat(JsonPath.<Integer>read(later, "$.run.restored")).isEqualTo(1);
    assertThat(stage.guns(ship)).containsExactly(stage.gun);
  }

  @Test
  void aMemberWhoseUndoGaveWayAtItsEnd_isTriedAgain_andUndoneOnce() throws Exception {
    LockRace.Held<?> other = race.hold(null, () -> jdbc.queryForList(JOURNAL, member));
    String run = start();
    awaitAttemptAfter(awaitAttemptAfter(null, "exchange_journal"), "exchange_journal");
    other.commit();

    String ended = awaitEnd(run);

    assertThat(JsonPath.<String>read(ended, "$.run.status")).isEqualTo("COMPLETED");
    assertThat(JsonPath.<Integer>read(ended, "$.run.membersDone")).isEqualTo(1);
    assertThat(JsonPath.<Integer>read(ended, "$.run.restored")).isEqualTo(1);
    assertThat(JsonPath.<List<String>>read(ended, "$.skipped[*].reason")).isEmpty();
    assertThat(stage.guns(ship)).containsExactly(stage.gun);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM audit_event WHERE subject_id = ?"
                    + " AND event_type = 'EXCHANGE_CHANGES_UNDONE'",
                Integer.class,
                registered))
        .isEqualTo(1);
    assertThat(
            meters
                .get(ExchangeMetricNames.EXCHANGE_UNDO)
                .tag("client_id", stage.client)
                .tag("outcome", "restored")
                .counter()
                .count())
        .isEqualTo(1.0);
  }

  @Test
  void aMemberBehindACatalogueTrigger_isTriedAgain_andUndoneOnce() throws Exception {
    LockRace.Held<?> trigger = race.hold(null, shipTypes::lockLoanerGrants);
    String run = start();
    awaitAttemptAfter(awaitAttemptAfter(null, GRANTS), GRANTS);
    trigger.commit();

    String ended = awaitEnd(run);

    assertThat(JsonPath.<String>read(ended, "$.run.status")).isEqualTo("COMPLETED");
    assertThat(JsonPath.<Integer>read(ended, "$.run.restored")).isEqualTo(1);
    assertThat(stage.guns(ship)).containsExactly(stage.gun);
  }

  /** Takes the hierarchy as a patch change does, and lets it go. */
  private boolean patchChange() {
    transactions.executeWithoutResult(_ -> hierarchy.lockExclusively());
    return true;
  }

  /**
   * Waits until a transaction that began after another one waits for a lock.
   *
   * @param earlier when the other one began, or {@code null} for none
   * @param statement a part of the statement that waits
   * @return when the waiting one began
   */
  private @NotNull Instant awaitAttemptAfter(@Nullable Instant earlier, @NotNull String statement) {
    return await("an attempt that waits for " + statement)
        .pollInterval(Duration.ofMillis(20))
        .atMost(Duration.ofSeconds(FREE_WITHIN_SECONDS))
        .until(
            () ->
                jdbc
                    .query(
                        "SELECT xact_start FROM pg_stat_activity WHERE wait_event_type = 'Lock'"
                            + " AND datname = current_database() AND query ILIKE ?",
                        (row, _) -> row.getTimestamp(1).toInstant(),
                        "%" + statement + "%")
                    .stream()
                    .filter(began -> earlier == null || began.isAfter(earlier))
                    .findFirst(),
            Optional::isPresent)
        .orElseThrow();
  }

  /** Starts a run over the last hour of the client and returns its id. */
  private @NotNull String start() throws Exception {
    return JsonPath.read(
        mockMvc
            .perform(
                post("/api/v1/connected-apps/admin/clients/" + registered + "/undo")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"since\":\"" + Instant.now().minus(1, ChronoUnit.HOURS) + "\"}")
                    .with(asAdmin()))
            .andExpect(status().isAccepted())
            .andReturn()
            .getResponse()
            .getContentAsString(),
        "$.id");
  }

  private @NotNull String awaitEnd(@NotNull String run) {
    return await("the end of the bulk undo")
        .pollInterval(Duration.ofMillis(100))
        .atMost(Duration.ofSeconds(60))
        .until(
            () ->
                mockMvc
                    .perform(get("/api/v1/connected-apps/admin/undo-runs/" + run).with(asAdmin()))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString(),
            body -> !"RUNNING".equals(JsonPath.read(body, "$.run.status")));
  }

  private @NotNull RequestPostProcessor asAdmin() {
    return jwt()
        .jwt(token -> token.subject(admin.toString()).claim("azp", "basetool-frontend"))
        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
  }
}
