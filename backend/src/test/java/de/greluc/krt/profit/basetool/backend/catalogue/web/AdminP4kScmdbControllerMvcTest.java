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

package de.greluc.krt.profit.basetool.backend.catalogue.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncCoordinator;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbDataClient;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbDisable;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbDisableRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbIssues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbSection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbVersion;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.kernel.Permissions;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.testcontext.LeafServiceMockTest;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * A curator reads the scmdb state, reads scmdb's set on demand and disables and enables an scmdb
 * address through the API, each write audited without the reason's text; a plain member reaches
 * none of it (REQ-P4K-097, REQ-P4K-099).
 */
@LeafServiceMockTest
@Transactional
class AdminP4kScmdbControllerMvcTest {

  private static final String BASE = "/api/v1/catalog/admin/import/p4k/scmdb";

  /** The reason every disable of these tests carries; no audit row may hold it. */
  private static final String REASON = "The upstream attach type is wrong.";

  /** The value every scmdb correction of these tests names, as JSON. */
  private static final String VALUE = "\"PowerPlant\"";

  /** The P4 change number of the run the read tests commit. */
  private static final long CHANGE = 987_654_321L;

  /** The holder name the lock test shows in the {@link SyncCoordinator} log lines. */
  private static final String HOLDER = "scmdb controller test";

  @Autowired private WebApplicationContext context;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private ScmdbDisableRepository disableRepository;
  @Autowired private ScmdbDataClient scmdbDataClient;
  @Autowired private SyncCoordinator syncCoordinator;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private EntityManager entityManager;

  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;

  /** The signed-in user; a real {@code app_user} row, since audit events name their actor. */
  private final UUID curatorId = UUID.randomUUID();

  /** The run a read test committed, {@code null} in every other test. */
  @Nullable private UUID committedRun;

  @BeforeEach
  void setUp() {
    jdbcTemplate.update(
        "INSERT INTO app_user (id, username, version) VALUES (?, ?, 0)",
        curatorId,
        "p4k-scmdb-" + curatorId);
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @AfterEach
  void removeTheCommittedRead() {
    if (committedRun == null) {
      return;
    }
    jdbcTemplate.update("DELETE FROM audit_event WHERE actor_user_id = ?", curatorId);
    jdbcTemplate.update("DELETE FROM p4k_scmdb_state WHERE channel = 'LIVE'");
    jdbcTemplate.update("DELETE FROM p4k_import_run WHERE id = ?", committedRun);
  }

  /**
   * Signs the request in as {@link #curatorId} with the given authorities.
   *
   * @param request the request
   * @param authorities the authorities
   * @return the signed-in request
   */
  private @NotNull MockHttpServletRequestBuilder as(
      @NotNull MockHttpServletRequestBuilder request, @NotNull String... authorities) {
    GrantedAuthority[] granted =
        Arrays.stream(authorities)
            .map(SimpleGrantedAuthority::new)
            .toArray(GrantedAuthority[]::new);
    return request.with(
        jwt().jwt(token -> token.subject(curatorId.toString())).authorities(granted));
  }

  /**
   * Signs the request in as a catalogue curator without {@code ROLE_ADMIN}.
   *
   * @param request the request
   * @return the signed-in request
   */
  private @NotNull MockHttpServletRequestBuilder asCurator(
      @NotNull MockHttpServletRequestBuilder request) {
    return as(request, "ROLE_CATALOGUE_CURATOR", Permissions.CATALOGUE_CORRECT);
  }

  /**
   * Writes a disable request's body.
   *
   * @param correctionId the correction
   * @param version the version the curator saw
   * @param reason the reason
   * @return the JSON body
   */
  private static @NotNull String disableBody(
      @NotNull UUID correctionId, long version, @NotNull String reason) {
    return "{\"correctionId\":\""
        + correctionId
        + "\",\"version\":"
        + version
        + ",\"reason\":"
        + quoted(reason)
        + "}";
  }

  /**
   * Quotes a text as a JSON string.
   *
   * @param text the text
   * @return the JSON string
   */
  private static @NotNull String quoted(@NotNull String text) {
    return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
  }

  /**
   * Stores a live correction of an item's type.
   *
   * @param source who made it
   * @return the stored correction
   */
  private @NotNull P4kCorrection correction(@NotNull P4kCorrectionSource source) {
    P4kCorrection correction = new P4kCorrection();
    correction.setKind(P4kKind.ITEM);
    correction.setRecordGuid(UUID.randomUUID());
    correction.setFieldPath("type");
    correction.setSource(source);
    correction.setCorrectedValue(VALUE);
    correction.setReasonEn("The attach type is wrong in this build.");
    if (source == P4kCorrectionSource.CURATOR) {
      correction.setCreatedBy(curatorId);
      correction.setReasonDe("Der Typ ist in diesem Build falsch.");
    }
    return correctionRepository.saveAndFlush(correction);
  }

  /**
   * Stores a disabled scmdb address.
   *
   * @return the stored disable
   */
  private @NotNull ScmdbDisable disable() {
    ScmdbDisable disable = new ScmdbDisable();
    disable.setKind(P4kKind.ITEM);
    disable.setRecordGuid(UUID.randomUUID());
    disable.setFieldPath("type");
    disable.setExpectedValue(VALUE);
    disable.setReason(REASON);
    disable.setDisabledAt(Instant.now());
    return disableRepository.saveAndFlush(disable);
  }

  /**
   * Reads the audit events about a subject, oldest first.
   *
   * @param subjectId the subject
   * @return the event types
   */
  private @NotNull List<String> events(@NotNull UUID subjectId) {
    entityManager.flush();
    return jdbcTemplate.queryForList(
        "SELECT event_type FROM audit_event WHERE subject_id = ? ORDER BY occurred_at, event_type",
        String.class,
        subjectId);
  }

  /**
   * Reads the details of one audit event about a subject.
   *
   * @param subjectId the subject
   * @param eventType the event type
   * @return the details
   */
  private @Nullable String details(@NotNull UUID subjectId, @NotNull String eventType) {
    entityManager.flush();
    return jdbcTemplate.queryForObject(
        "SELECT details FROM audit_event WHERE subject_id = ? AND event_type = ?",
        String.class,
        subjectId,
        eventType);
  }

  /**
   * Counts the committed scmdb state rows.
   *
   * @return the count
   */
  private int stateRows() {
    Integer rows =
        jdbcTemplate.queryForObject("SELECT count(*) FROM p4k_scmdb_state", Integer.class);
    return rows == null ? 0 : rows;
  }

  /**
   * Commits {@link #curatorId} and an applied run of change {@link #CHANGE} that is the last one,
   * for a test without a test transaction; {@link #removeTheCommittedRead} removes the run, the
   * state and the audit rows again.
   */
  private void commitAnAppliedRun() {
    committed.user(curatorId);
    assertThat(stateRows()).as("no scmdb state may be committed before the read test").isZero();
    UUID run = UUID.randomUUID();
    jdbcTemplate.update(
        "INSERT INTO p4k_import_run (id, channel, build_branch, build_version, change_number,"
            + " build_id, created_by, applied_at) VALUES (?, 'LIVE', 'sc-alpha-4.10', '4.10.3', ?,"
            + " 'scmdb-test-build', ?, now() + interval '100 years')",
        run,
        CHANGE,
        curatorId);
    committedRun = run;
  }

  /**
   * Waits for a latch, keeping the thread's interrupt flag.
   *
   * @param latch the latch
   */
  private static void awaitQuietly(@NotNull CountDownLatch latch) {
    try {
      latch.await();
    } catch (InterruptedException _) {
      Thread.currentThread().interrupt();
    }
  }

  @Test
  void aPlainMember_isRefusedOnEveryRoute() throws Exception {
    mockMvc.perform(as(get(BASE), "ROLE_KRT_MEMBER")).andExpect(status().isForbidden());
    mockMvc.perform(as(post(BASE + "/read"), "ROLE_KRT_MEMBER")).andExpect(status().isForbidden());
    mockMvc
        .perform(
            as(post(BASE + "/disables"), "ROLE_KRT_MEMBER")
                .contentType(MediaType.APPLICATION_JSON)
                .content(disableBody(UUID.randomUUID(), 0, REASON)))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            as(delete(BASE + "/disables/" + UUID.randomUUID()), "ROLE_KRT_MEMBER")
                .param("version", "0"))
        .andExpect(status().isForbidden());
  }

  @Test
  void aCuratorAndAnAdmin_readTheState() throws Exception {
    P4kCorrection scmdb = correction(P4kCorrectionSource.SCMDB);
    ScmdbDisable disable = disable();

    mockMvc
        .perform(asCurator(get(BASE)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.corrections[*].id", hasItem(scmdb.getId().toString())))
        .andExpect(jsonPath("$.disables[*].id", hasItem(disable.getId().toString())));
    mockMvc
        .perform(as(get(BASE), "ROLE_ADMIN"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.corrections[*].id", hasItem(scmdb.getId().toString())));
  }

  @Test
  void aDisableOfALiveScmdbCorrection_liftsIt_andIsAuditedWithoutItsReason() throws Exception {
    P4kCorrection scmdb = correction(P4kCorrectionSource.SCMDB);

    String body =
        mockMvc
            .perform(
                asCurator(post(BASE + "/disables"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(disableBody(scmdb.getId(), scmdb.getVersion(), REASON)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.kind").value("ITEM"))
            .andExpect(jsonPath("$.recordGuid").value(scmdb.getRecordGuid().toString()))
            .andExpect(jsonPath("$.fieldPath").value("type"))
            .andExpect(jsonPath("$.expectedValue").value(VALUE))
            .andExpect(jsonPath("$.reason").value(REASON))
            .andReturn()
            .getResponse()
            .getContentAsString();
    UUID disableId = UUID.fromString(JsonPath.read(body, "$.id"));

    P4kCorrection lifted = correctionRepository.findById(scmdb.getId()).orElseThrow();
    assertThat(lifted.getLiftedAt()).isNotNull();
    assertThat(lifted.getLiftedBy()).isEqualTo(curatorId);
    mockMvc
        .perform(asCurator(get(BASE)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.disables[*].id", hasItem(disableId.toString())))
        .andExpect(jsonPath("$.corrections[*].id", not(hasItem(scmdb.getId().toString()))));
    assertThat(events(scmdb.getId())).containsExactly("CATALOGUE_CORRECTION_LIFTED");
    assertThat(details(scmdb.getId(), "CATALOGUE_CORRECTION_LIFTED"))
        .contains("fieldPath=type", "source=SCMDB");
    assertThat(events(disableId)).containsExactly("CATALOGUE_SCMDB_DISABLED");
    assertThat(details(disableId, "CATALOGUE_SCMDB_DISABLED"))
        .contains("kind=ITEM", "fieldPath=type", "reasonLength=" + REASON.length())
        .doesNotContain(REASON);
  }

  @Test
  void aDisableOfACuratorsCorrection_isABadRequest() throws Exception {
    P4kCorrection curator = correction(P4kCorrectionSource.CURATOR);

    mockMvc
        .perform(
            asCurator(post(BASE + "/disables"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(disableBody(curator.getId(), curator.getVersion(), REASON)))
        .andExpect(status().isBadRequest());

    assertThat(correctionRepository.findById(curator.getId()).orElseThrow().getLiftedAt()).isNull();
    assertThat(
            disableRepository.existsByKindAndRecordGuidAndFieldPath(
                P4kKind.ITEM, curator.getRecordGuid(), "type"))
        .isFalse();
  }

  @Test
  void aReasonOverSeveralLines_isABadRequest() throws Exception {
    P4kCorrection scmdb = correction(P4kCorrectionSource.SCMDB);

    mockMvc
        .perform(
            asCurator(post(BASE + "/disables"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(disableBody(scmdb.getId(), scmdb.getVersion(), "Line one.\nLine two.")))
        .andExpect(status().isBadRequest());

    assertThat(correctionRepository.findById(scmdb.getId()).orElseThrow().getLiftedAt()).isNull();
    assertThat(
            disableRepository.existsByKindAndRecordGuidAndFieldPath(
                P4kKind.ITEM, scmdb.getRecordGuid(), "type"))
        .isFalse();
  }

  @Test
  void aDisableOnAStaleVersion_isAConflict() throws Exception {
    P4kCorrection scmdb = correction(P4kCorrectionSource.SCMDB);

    mockMvc
        .perform(
            asCurator(post(BASE + "/disables"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(disableBody(scmdb.getId(), scmdb.getVersion() + 1, REASON)))
        .andExpect(status().isConflict());

    assertThat(correctionRepository.findById(scmdb.getId()).orElseThrow().getLiftedAt()).isNull();
    assertThat(
            disableRepository.existsByKindAndRecordGuidAndFieldPath(
                P4kKind.ITEM, scmdb.getRecordGuid(), "type"))
        .isFalse();
  }

  @Test
  void anEnable_removesTheDisable_andIsAuditedWithoutItsReason() throws Exception {
    ScmdbDisable disable = disable();

    mockMvc
        .perform(
            asCurator(delete(BASE + "/disables/" + disable.getId()))
                .param("version", String.valueOf(disable.getVersion())))
        .andExpect(status().isNoContent());

    assertThat(disableRepository.findById(disable.getId())).isEmpty();
    assertThat(events(disable.getId())).containsExactly("CATALOGUE_SCMDB_ENABLED");
    assertThat(details(disable.getId(), "CATALOGUE_SCMDB_ENABLED"))
        .contains("kind=ITEM", "fieldPath=type", "reasonLength=" + REASON.length())
        .doesNotContain(REASON);
  }

  @Test
  void anEnableOnAStaleVersion_isAConflict_andKeepsTheDisable() throws Exception {
    ScmdbDisable disable = disable();

    mockMvc
        .perform(
            asCurator(delete(BASE + "/disables/" + disable.getId()))
                .param("version", String.valueOf(disable.getVersion() + 1)))
        .andExpect(status().isConflict());

    assertThat(disableRepository.findById(disable.getId())).isPresent();
  }

  @Test
  void aReadWithoutAnAppliedImport_isABadRequest() throws Exception {
    assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM p4k_import_run", Integer.class))
        .as("the read test needs a database without a committed P4K run")
        .isZero();

    mockMvc.perform(asCurator(post(BASE + "/read"))).andExpect(status().isBadRequest());

    verify(scmdbDataClient, never()).latestLive();
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void aRead_storesTheSetOfTheLastAppliedBuild_andAnswersWithItsOutcome() throws Exception {
    commitAnAppliedRun();
    ScmdbVersion version = new ScmdbVersion("4.10.3-live." + CHANGE, "live", CHANGE);
    String json = "{\"entities\":{\"" + UUID.randomUUID() + "\":{\"expected\":{}}}}";
    when(scmdbDataClient.latestLive()).thenReturn(version);
    when(scmdbDataClient.issues(version))
        .thenReturn(
            new ScmdbSet(
                version, json, new ScmdbIssues(List.of(), Map.of(ScmdbSection.ENTITY, 1))));

    mockMvc
        .perform(asCurator(post(BASE + "/read")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lastOutcome").value("READ"))
        .andExpect(jsonPath("$.setVersion").value(version.text()))
        .andExpect(jsonPath("$.buildChangeNumber").value(CHANGE))
        .andExpect(jsonPath("$.entities").value(1))
        .andExpect(jsonPath("$.mismatchSince").doesNotExist());

    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT set_json FROM p4k_scmdb_state WHERE channel = 'LIVE'", String.class))
        .isEqualTo(json);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT details FROM audit_event WHERE event_type = 'CATALOGUE_SCMDB_READ'"
                    + " AND actor_user_id = ?",
                String.class,
                curatorId))
        .contains("outcome=READ", "buildChangeNumber=" + CHANGE, "entities=1");
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void aReadWhileAnotherHolderKeepsTheSyncLock_isAConflict() throws Exception {
    commitAnAppliedRun();
    CountDownLatch held = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Thread holder =
        Thread.ofVirtual()
            .start(() ->
                syncCoordinator.runExclusively(
                    HOLDER,
                    () -> {
                      held.countDown();
                      awaitQuietly(release);
                    }));
    try {
      assertThat(held.await(10, TimeUnit.SECONDS)).isTrue();

      mockMvc.perform(asCurator(post(BASE + "/read"))).andExpect(status().isConflict());
    } finally {
      release.countDown();
      holder.join();
    }

    verify(scmdbDataClient, never()).latestLive();
    assertThat(stateRows()).isZero();
  }
}
