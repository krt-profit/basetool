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

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeRetentionTask;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClient;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientStatus;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettings;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettingsRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.KnownExchangeClients;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.platform.api.ActingMemberHeader;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * An org-stock change set repeated under its {@code Idempotency-Key} books once and gets the first
 * result again: after a lost answer, while the first request still runs, and after the member
 * confirmed a held set (REQ-XCH-045). Writes commit.
 */
@SpringBootTest
class ExchangeOrgStockRepeatTest {

  private static final String CHANGES = "/api/v1/exchange/org-stock/changes";
  private static final String MEMBERS = "/api/v1/exchange/org-stock/members";
  private static final String GATEWAY = "55555555-5555-5555-5555-555555555555";
  private static final String INSTALLATION = "Rx9_" + "r".repeat(39);
  private static final String REUSED = "IDEMPOTENCY_KEY_REUSED";
  private static final int WAIT_SECONDS = 20;

  @Autowired private WebApplicationContext context;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private ExchangeClientRepository clientRepository;
  @Autowired private ExchangeSettingsRepository settingsRepository;
  @Autowired private KnownExchangeClients knownClients;
  @Autowired private ExchangeChangeRetentionTask retentionTask;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private JsonMapper jsonMapper;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private MeterRegistry meterRegistry;

  private final List<UUID> users = new ArrayList<>();
  private final List<String> clients = new ArrayList<>();
  private final String key = UUID.randomUUID().toString();

  private MockMvc mockMvc;
  private TransactionTemplate transaction;
  private UUID writer;
  private UUID holder;
  private UUID pool;
  private UUID material;
  private UUID location;
  private String holderRef;
  private String client;
  private boolean wasEnabled;

  @BeforeEach
  void setUp() throws Exception {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    transaction = new TransactionTemplate(transactionManager);
    ExchangeSettings settings =
        settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElseThrow();
    wasEnabled = settings.isEnabled();
    settings.setEnabled(true);
    settingsRepository.saveAndFlush(settings);
    writer = user("writer");
    holder = user("holder");
    client = client();
    pool = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO org_unit (id, kind, name, shorthand, active, is_profit_eligible)"
            + " VALUES (?, 'SPECIAL_COMMAND', ?, ?, TRUE, FALSE)",
        pool,
        "Repeat " + pool,
        "R" + pool.toString().substring(0, 8));
    joins(writer, true);
    joins(holder, false);
    material = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO material (id, name, type, quantity_type, is_manual_raw_material,
                              is_job_order, is_visible, source_systems)
        VALUES (?, ?, 'RAW', 'SCU', false, false, true, 'UEX_ONLY')
        """,
        material,
        "Repeat " + material);
    location = UUID.randomUUID();
    TestPlaces.insertLocation(jdbc, location, "Repeat " + location);
    holderRef = holderRef();
  }

  @AfterEach
  void tearDown() {
    clients.forEach(id -> jdbc.update("DELETE FROM exchange_client WHERE client_id = ?", id));
    for (UUID id : users) {
      jdbc.update("DELETE FROM inventory_item WHERE user_id = ?", id);
      jdbc.update("DELETE FROM org_unit_membership WHERE user_id = ?", id);
      jdbc.update("DELETE FROM user_roles WHERE user_id = ?", id);
      jdbc.update("DELETE FROM notification WHERE recipient_user_id = ?", id);
      jdbc.update("DELETE FROM app_user WHERE id = ?", id);
    }
    jdbc.update("DELETE FROM org_unit WHERE id = ?", pool);
    jdbc.update("DELETE FROM material WHERE id = ?", material);
    TestPlaces.deleteLocation(jdbc, location);
    ExchangeSettings settings =
        settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElseThrow();
    settings.setEnabled(wasEnabled);
    settingsRepository.saveAndFlush(settings);
  }

  @Test
  void aRepeatAfterALostAnswerGetsTheFirstResultAndBooksAndAuditsOnce() throws Exception {
    String changeSet = ops(bookIn("50"));

    MockHttpServletResponse first = send(changeSet, key);
    MockHttpServletResponse repeat = send(changeSet, key);

    assertThat(first.getStatus()).as(first.getContentAsString()).isEqualTo(200);
    assertThat(applied(first)).isEqualTo(1);
    assertThat(repeat.getStatus()).as(repeat.getContentAsString()).isEqualTo(200);
    assertThat(json(repeat)).isEqualTo(json(first));
    assertThat(bookedAmounts()).containsExactly(50.0);
    assertThat(count("SELECT count(*) FROM audit_event WHERE actor_user_id = ?", writer))
        .isEqualTo(1);
    assertThat(count("SELECT count(*) FROM exchange_journal WHERE user_id = ?", writer))
        .isEqualTo(1);
    assertThat(writes("applied")).isEqualTo(1);
    assertThat(writes("replayed")).isEqualTo(1);
  }

  @Test
  void aRepeatAfterTheMemberUndidTheWriteGetsTheFirstResultAndBooksNothing() throws Exception {
    String changeSet = ops(bookIn("50"));
    MockHttpServletResponse first = send(changeSet, key);

    MockHttpServletResponse undone =
        inTheBrowser(
            "/api/v1/connected-apps/" + client + "/undo",
            "{\"since\":\"" + Instant.now().minus(Duration.ofHours(1)) + "\"}");
    assertThat(undone.getStatus()).as(undone.getContentAsString()).isEqualTo(200);
    assertThat(bookedAmounts()).isEmpty();

    assertThat(json(send(changeSet, key))).isEqualTo(json(first));
    assertThat(bookedAmounts()).isEmpty();
  }

  @Test
  void aRepeatAfterTheMemberLostTheRightGetsTheFirstResultAndBooksNothing() throws Exception {
    String changeSet = ops(bookIn("50"));
    MockHttpServletResponse first = send(changeSet, key);
    jdbc.update("UPDATE org_unit_membership SET is_logistician = FALSE WHERE user_id = ?", writer);

    assertThat(json(send(changeSet, key))).isEqualTo(json(first));
    assertThat(bookedAmounts()).containsExactly(50.0);
  }

  @Test
  void aRepeatWhileTheFirstRequestStillRunsWaitsForItAndBooksNothingItself() throws Exception {
    String changeSet = ops(bookIn("50"));
    CountDownLatch booked = new CountDownLatch(1);
    CountDownLatch commit = new CountDownLatch(1);

    try (ExecutorService requests = Executors.newFixedThreadPool(2)) {
      Future<MockHttpServletResponse> first =
          requests.submit(() -> sendAndHold(changeSet, booked, commit));
      assertThat(booked.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
      Future<MockHttpServletResponse> second = requests.submit(() -> send(changeSet, key));
      try {
        await()
            .atMost(Duration.ofSeconds(WAIT_SECONDS))
            .until(() -> second.isDone() || waitsForAnAdvisoryLock());
        assertThat(second.isDone()).as("the repeat answered before the first committed").isFalse();
      } finally {
        commit.countDown();
      }

      assertThat(applied(first.get())).isEqualTo(1);
      assertThat(second.get().getStatus()).isEqualTo(200);
      assertThat(json(second.get())).isEqualTo(json(first.get()));
    }
    assertThat(bookedAmounts()).containsExactly(50.0);
  }

  @Test
  void aRepeatThatWaitsTooLongIsToldToRetryAndNothingOfItIsKept() throws Exception {
    String changeSet = ops(bookIn("50"));
    CountDownLatch booked = new CountDownLatch(1);
    CountDownLatch rollBack = new CountDownLatch(1);

    try (ExecutorService requests = Executors.newSingleThreadExecutor()) {
      Future<?> first =
          requests.submit(() ->
              transaction.executeWithoutResult(status -> {
                try {
                  send(changeSet, key);
                  booked.countDown();
                  rollBack.await(WAIT_SECONDS, TimeUnit.SECONDS);
                } catch (Exception e) {
                  throw new IllegalStateException(e);
                }
                status.setRollbackOnly();
              }));
      assertThat(booked.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
      try {
        MockHttpServletResponse waited =
            transaction.execute(status -> {
              jdbc.execute("SET LOCAL lock_timeout = '300ms'");
              MockHttpServletResponse answer = sendUnchecked(changeSet);
              status.setRollbackOnly();
              return answer;
            });
        assertThat(waited).isNotNull();
        assertThat(waited.getStatus()).as(waited.getContentAsString()).isEqualTo(409);
        assertThat(code(waited)).isEqualTo("PESSIMISTIC_LOCK");
      } finally {
        rollBack.countDown();
      }
      first.get();
    }
    assertThat(keptWrites()).isZero();
    assertThat(bookedAmounts()).isEmpty();

    assertThat(applied(send(changeSet, key))).isEqualTo(1);
    assertThat(bookedAmounts()).containsExactly(50.0);
  }

  @Test
  void theKeyWithAnotherChangeSetIsRefusedAndBooksNothing() throws Exception {
    send(ops(bookIn("50")), key);

    MockHttpServletResponse other = send(ops(bookIn("51")), key);

    assertThat(other.getStatus()).as(other.getContentAsString()).isEqualTo(422);
    assertThat(code(other)).isEqualTo(REUSED);
    assertThat(bookedAmounts()).containsExactly(50.0);
  }

  @Test
  void aSetWithARefusedOpIsKeptWithItsRefusalAndItsGoodOpBooksOnce() throws Exception {
    String changeSet = ops(bookIn("7.25"), bookOutOfAnUnknownEntry("op-2"));

    MockHttpServletResponse first = send(changeSet, key);
    MockHttpServletResponse repeat = send(changeSet, key);

    assertThat(applied(first)).isEqualTo(1);
    assertThat(JsonPath.<Integer>read(first.getContentAsString(), "$.notApplied")).isEqualTo(1);
    assertThat(JsonPath.<String>read(first.getContentAsString(), "$.results[0].reason"))
        .isEqualTo("NOT_PERMITTED");
    assertThat(json(repeat)).isEqualTo(json(first));
    assertThat(bookedAmounts()).containsExactly(7.25);
  }

  @Test
  void theKeptResultHoldsNoNoteNameOrAmount() throws Exception {
    String withNote = bookIn("7.25").replace("\"stolen\"", "\"note\":\"Hangar 3\",\"stolen\"");

    send(ops(withNote, bookOutOfAnUnknownEntry("op-2")), key);

    String kept =
        jdbc.queryForObject(
            "SELECT result FROM exchange_keyed_write WHERE user_id = ?", String.class, writer);
    assertThat(fieldNames(jsonMapper.readTree(kept)))
        .containsExactlyInAnyOrder(
            "dryRun",
            "applied",
            "unchanged",
            "notApplied",
            "results",
            "index",
            "result",
            "reason",
            "offersReduced",
            "offersRemoved");
    assertThat(kept)
        .doesNotContain("Hangar 3", "7.25", "Repeat", holderRef, holder.toString())
        .doesNotContain(pool.toString(), material.toString(), location.toString());
  }

  @Test
  void aSetThatAppliedNothingIsNotKeptSoItsRepeatIsEvaluatedAgain() throws Exception {
    String changeSet = ops(bookIn("50"));
    jdbc.update("UPDATE org_unit_membership SET is_logistician = FALSE WHERE user_id = ?", writer);

    MockHttpServletResponse refused = send(changeSet, key);
    assertThat(refused.getStatus()).as(refused.getContentAsString()).isEqualTo(200);
    assertThat(applied(refused)).isZero();
    assertThat(keptWrites()).isZero();

    jdbc.update("UPDATE org_unit_membership SET is_logistician = TRUE WHERE user_id = ?", writer);
    assertThat(applied(send(changeSet, key))).isEqualTo(1);
    assertThat(bookedAmounts()).containsExactly(50.0);
  }

  @Test
  void aSetWhoseTransactionFailsAfterItsOpsRanKeepsNothing() throws Exception {
    String changeSet = ops(bookIn("50"));

    transaction.executeWithoutResult(status -> {
      assertThat(sendUnchecked(changeSet).getStatus()).isEqualTo(200);
      status.setRollbackOnly();
    });

    assertThat(keptWrites()).isZero();
    assertThat(bookedAmounts()).isEmpty();
    assertThat(applied(send(changeSet, key))).isEqualTo(1);
    assertThat(bookedAmounts()).containsExactly(50.0);
  }

  @Test
  void aDryRunNeitherKeepsNorReadsTheKey() throws Exception {
    String dryRun = ops(bookIn("50")).replace("]}", "],\"dryRun\":true}");

    assertThat(applied(send(dryRun, key))).isEqualTo(1);
    assertThat(keptWrites()).isZero();

    send(ops(bookIn("50")), key);
    MockHttpServletResponse again = send(dryRun, key);
    assertThat(again.getStatus()).as(again.getContentAsString()).isEqualTo(200);
    assertThat(JsonPath.<Boolean>read(again.getContentAsString(), "$.dryRun")).isTrue();
  }

  @Test
  void aSetWithoutAKeyIsBookedAndNotKept() throws Exception {
    assertThat(applied(send(ops(bookIn("50")), null))).isEqualTo(1);

    assertThat(keptWrites()).isZero();
  }

  @Test
  void theSameKeyOfAnotherApplicationBooksOnItsOwn() throws Exception {
    send(ops(bookIn("50")), key);
    client = client();
    holderRef = holderRef();

    assertThat(applied(send(ops(bookIn("50")), key))).isEqualTo(1);

    assertThat(bookedAmounts().stream().mapToDouble(Double::doubleValue).sum()).isEqualTo(100.0);
  }

  @Test
  void theSameKeyOfAnotherMemberBooksOnItsOwn() throws Exception {
    send(ops(bookIn("50")), key);
    writer = user("other");
    joins(writer, true);
    holderRef = holderRef();

    assertThat(applied(send(ops(bookIn("50")), key))).isEqualTo(1);

    assertThat(bookedAmounts().stream().mapToDouble(Double::doubleValue).sum()).isEqualTo(100.0);
  }

  @Test
  void aHeldSetIsKeptOnceTheMemberConfirmsItSoNeitherARepeatNorASecondConfirmationBooksAgain()
      throws Exception {
    List<String> ops = new ArrayList<>();
    ops.add(bookIn("50"));
    for (int i = 0; i < 6; i++) {
      ops.add(bookOut(stock()));
    }
    String changeSet = ops(ops.toArray(String[]::new));
    MockHttpServletResponse held = send(changeSet, key);
    assertThat(code(held)).isEqualTo("MASS_CHANGE_CONFIRMATION_REQUIRED");
    assertThat(keptWrites()).isZero();

    MockHttpServletResponse confirmed = confirm(changeSet, key);
    assertThat(confirmed.getStatus()).as(confirmed.getContentAsString()).isEqualTo(200);
    MockHttpServletResponse confirmedAgain = confirm(changeSet, key);
    MockHttpServletResponse repeat = send(changeSet, key);

    assertThat(applied(confirmed)).isEqualTo(7);
    assertThat(json(confirmedAgain)).isEqualTo(json(confirmed));
    assertThat(repeat.getStatus()).as(repeat.getContentAsString()).isEqualTo(200);
    assertThat(applied(repeat)).isEqualTo(7);
    assertThat(bookedAmounts()).containsExactly(50.0);
    assertThat(
            count(
                "SELECT count(*) FROM audit_event WHERE target_user_id = ?"
                    + " AND event_type = 'EXCHANGE_MASS_CHANGE_CONFIRMED'",
                writer))
        .isEqualTo(1);
    assertThat(counted(ExchangeMetricNames.EXCHANGE_MASS_CHANGES_CONFIRMED)).isEqualTo(1);
    assertThat(writes("replayed")).isEqualTo(2);
  }

  @Test
  void theNightlyPurgeDeletesAKeyAfterSevenDaysAndLeavesAYoungerOne() throws Exception {
    String young = UUID.randomUUID().toString();
    send(ops(bookIn("50")), key);
    send(ops(bookIn("51")), young);
    age(key, "7 days 1 minute");
    age(young, "6 days 23 hours");

    retentionTask.purgeExpiredChanges();

    assertThat(
            jdbc.queryForList(
                "SELECT idempotency_key FROM exchange_keyed_write WHERE user_id = ?",
                String.class,
                writer))
        .containsExactly(young);
  }

  @Test
  void theKeysGoWithTheMembersAccount() throws Exception {
    send(ops(bookIn("50")), key);
    assertThat(keptWrites()).isEqualTo(1);

    jdbc.update("DELETE FROM org_unit_membership WHERE user_id = ?", writer);
    jdbc.update("DELETE FROM user_roles WHERE user_id = ?", writer);
    jdbc.update("DELETE FROM app_user WHERE id = ?", writer);

    assertThat(keptWrites()).isZero();
  }

  /**
   * Sends a change set as the gateway relays it.
   *
   * @param changeSet the change set
   * @param idempotencyKey the relayed key, or {@code null} for none
   * @return the answer
   */
  private @NotNull MockHttpServletResponse send(
      @NotNull String changeSet, @Nullable String idempotencyKey) throws Exception {
    MockHttpServletRequestBuilder request =
        relayed(post(CHANGES)).contentType(MediaType.APPLICATION_JSON).content(changeSet);
    if (idempotencyKey != null) {
      request.header(ActingMemberHeader.EXCHANGE_IDEMPOTENCY_KEY_HEADER, idempotencyKey);
    }
    return mockMvc.perform(request).andReturn().getResponse();
  }

  /**
   * Sends a change set under the test's key from inside a transaction callback.
   *
   * @param changeSet the change set
   * @return the answer
   */
  private @NotNull MockHttpServletResponse sendUnchecked(@NotNull String changeSet) {
    try {
      return send(changeSet, key);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  /**
   * Sends a change set under the test's key and keeps its transaction open until told to commit.
   *
   * @param changeSet the change set
   * @param booked counted down once the ops ran
   * @param commit awaited before the commit
   * @return the answer
   */
  private @NotNull MockHttpServletResponse sendAndHold(
      @NotNull String changeSet, @NotNull CountDownLatch booked, @NotNull CountDownLatch commit) {
    MockHttpServletResponse answer =
        transaction.execute(_ -> {
          MockHttpServletResponse response = sendUnchecked(changeSet);
          booked.countDown();
          try {
            commit.await(WAIT_SECONDS, TimeUnit.SECONDS);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
          return response;
        });
    if (answer == null) {
      throw new IllegalStateException("The transaction returned no answer");
    }
    return answer;
  }

  /**
   * Confirms a held change set in the member's browser session.
   *
   * @param changeSet the change set
   * @param idempotencyKey the key the gateway staged with it
   * @return the answer
   */
  private @NotNull MockHttpServletResponse confirm(
      @NotNull String changeSet, @NotNull String idempotencyKey) throws Exception {
    String request =
        ("{\"clientId\":\"%s\",\"installationKey\":\"%s\",\"resource\":\"org-stock\","
                + "\"changeSet\":\"%s\",\"stagedAt\":\"%s\",\"idempotencyKey\":\"%s\"}")
            .formatted(
                client,
                INSTALLATION,
                changeSet.replace("\"", "\\\""),
                Instant.now(),
                idempotencyKey);
    return inTheBrowser("/api/v1/connected-apps/mass-changes/confirm", request);
  }

  /**
   * Posts a request from the member's own browser session.
   *
   * @param path the path
   * @param body the JSON body
   * @return the answer
   */
  private @NotNull MockHttpServletResponse inTheBrowser(@NotNull String path, @NotNull String body)
      throws Exception {
    return mockMvc
        .perform(
            post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(
                    jwt()
                        .jwt(t -> t.subject(writer.toString()).claim("azp", "basetool-frontend"))
                        .authorities(
                            new SimpleGrantedAuthority(Roles.authority(Roles.KRT_MEMBER)))))
        .andReturn()
        .getResponse();
  }

  /**
   * Tells whether a session of this database waits for an advisory lock.
   *
   * @return whether one waits
   */
  private boolean waitsForAnAdvisoryLock() {
    return count(
            "SELECT count(*) FROM pg_locks l JOIN pg_database d ON d.oid = l.database"
                + " WHERE l.locktype = 'advisory' AND NOT l.granted"
                + " AND d.datname = current_database()")
        > 0;
  }

  private long count(@NotNull String sql, @NotNull Object... args) {
    Long count = jdbc.queryForObject(sql, Long.class, args);
    return count == null ? 0 : count;
  }

  /**
   * Reads the write counter of the current client for one outcome.
   *
   * @param outcome the outcome
   * @return its count, {@code 0} when it has none yet
   */
  private double writes(@NotNull String outcome) {
    return counted(ExchangeMetricNames.EXCHANGE_WRITES, MetricNames.TAG_OUTCOME, outcome);
  }

  /**
   * Reads one of the current client's org-stock counters.
   *
   * @param name the counter's name
   * @param tags its further tags, names and values in turn
   * @return its count, {@code 0} when it has none yet
   */
  private double counted(@NotNull String name, @NotNull String... tags) {
    Counter counter =
        meterRegistry
            .find(name)
            .tags(MetricNames.TAG_CLIENT_ID, client, ExchangeMetricNames.TAG_RESOURCE, "org_stock")
            .tags(tags)
            .counter();
    return counter == null ? 0 : counter.count();
  }

  private long keptWrites() {
    return count("SELECT count(*) FROM exchange_keyed_write WHERE user_id = ?", writer);
  }

  private void age(@NotNull String idempotencyKey, @NotNull String age) {
    jdbc.update(
        "UPDATE exchange_keyed_write SET recorded_at = now() - CAST(? AS interval)"
            + " WHERE user_id = ? AND idempotency_key = ?",
        age,
        writer,
        idempotencyKey);
  }

  private @NotNull List<Double> bookedAmounts() {
    return jdbc.queryForList(
        "SELECT amount FROM inventory_item WHERE owning_org_unit_id = ? AND quality = 500",
        Double.class,
        pool);
  }

  private @NotNull JsonNode json(@NotNull MockHttpServletResponse response) throws Exception {
    return jsonMapper.readTree(response.getContentAsString());
  }

  private static int applied(@NotNull MockHttpServletResponse response) throws Exception {
    return JsonPath.<Integer>read(response.getContentAsString(), "$.applied");
  }

  private static @NotNull String code(@NotNull MockHttpServletResponse response) throws Exception {
    return JsonPath.read(response.getContentAsString(), "$.code");
  }

  /**
   * Collects the names of every field of a JSON value, at any depth.
   *
   * @param node the value
   * @return the names
   */
  private static @NotNull Set<String> fieldNames(@NotNull JsonNode node) {
    Set<String> names = new TreeSet<>(node.propertyNames());
    node.forEach(child -> names.addAll(fieldNames(child)));
    return names;
  }

  private static @NotNull String ops(@NotNull String... ops) {
    return "{\"ops\":[" + String.join(",", ops) + "]}";
  }

  /**
   * Builds a book-in of the test's material at quality 500 for the holder.
   *
   * @param amount the amount in SCU
   * @return the op
   */
  private @NotNull String bookIn(@NotNull String amount) {
    return ("{\"op\":\"book-in\",\"unit\":\"%s\",\"holder\":\"%s\",\"material\":{\"bt\":\"%s\"},"
            + "\"location\":{\"name\":\"Repeat %s\"},\"quality\":500,\"stolen\":false,"
            + "\"quantity\":{\"amount\":%s,\"unit\":\"SCU\"}}")
        .formatted(pool, holderRef, material, location, amount);
  }

  private @NotNull String bookOut(@NotNull UUID entry) {
    return ("{\"op\":\"book-out\",\"unit\":\"%s\",\"entry\":\"%s\",\"version\":0,"
            + "\"quantity\":{\"amount\":1,\"unit\":\"SCU\"}}")
        .formatted(pool, entry);
  }

  private @NotNull String bookOutOfAnUnknownEntry(@NotNull String opId) {
    return bookOut(UUID.randomUUID()).replace("{\"op\":", "{\"opId\":\"" + opId + "\",\"op\":");
  }

  /**
   * Seeds an entry of 1 SCU at quality 1 in the pool.
   *
   * @return its id
   */
  private @NotNull UUID stock() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO inventory_item (id, user_id, material_id, location_id, quality, amount,
                                    personal, stolen, owning_org_unit_id, version)
        VALUES (?, ?, ?, ?, 1, 1, false, false, ?, 0)
        """,
        id,
        holder,
        material,
        location,
        pool);
    return id;
  }

  private void joins(@NotNull UUID user, boolean logistician) {
    jdbc.update(
        "INSERT INTO org_unit_membership (user_id, org_unit_id, role, is_logistician)"
            + " VALUES (?, ?, 'MEMBER', ?)",
        user,
        pool,
        logistician);
  }

  private @NotNull UUID user(@NotNull String username) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(username + "-" + UUID.randomUUID());
    user.setApprovalStatus(ApprovalStatus.ACTIVE);
    user.setInKeycloak(true);
    user.setRoles(new HashSet<>(Set.of(roleRepository.findByCode(Roles.KRT_MEMBER).orElseThrow())));
    UUID id = userRepository.saveAndFlush(user).getId();
    users.add(id);
    return id;
  }

  private @NotNull String client() {
    String id = "vk-" + UUID.randomUUID().toString().substring(0, 8);
    ExchangeClient registered = new ExchangeClient();
    registered.setClientId(id);
    registered.setDisplayName("VerseKit");
    registered.setStatus(ExchangeClientStatus.ACTIVE);
    registered.setCapabilities(
        EnumSet.of(ExchangeCapability.CONNECT, ExchangeCapability.ORGSTOCK_WRITE));
    clientRepository.saveAndFlush(registered);
    knownClients.invalidate();
    clients.add(id);
    return id;
  }

  /**
   * Reads the holder's pseudonym from the pool's roster.
   *
   * @return the ref a book-in names the holder with
   */
  private @NotNull String holderRef() throws Exception {
    String name = "Roster " + holder;
    jdbc.update("UPDATE app_user SET display_name = ? WHERE id = ?", name, holder);
    String roster =
        mockMvc
            .perform(relayed(get(MEMBERS + "?unit=" + pool)))
            .andReturn()
            .getResponse()
            .getContentAsString();
    List<String> refs = JsonPath.read(roster, "$.items[?(@.name == '" + name + "')].ref");
    assertThat(refs).hasSize(1);
    return refs.getFirst();
  }

  private @NotNull MockHttpServletRequestBuilder relayed(
      @NotNull MockHttpServletRequestBuilder request) {
    return request
        .with(jwt().jwt(t -> t.subject(GATEWAY).claim("azp", "test-ingest-gateway")))
        .header(ActingMemberHeader.ON_BEHALF_OF_HEADER, writer.toString())
        .header(ActingMemberHeader.EXCHANGE_CLIENT_HEADER, client)
        .header(ActingMemberHeader.EXCHANGE_CAPABILITIES_HEADER, "exchange.orgstock.write")
        .header(ActingMemberHeader.EXCHANGE_INSTALLATION_HEADER, INSTALLATION);
  }
}
