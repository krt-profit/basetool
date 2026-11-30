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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueAdminLiveSync;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ExternalSyncRun;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ExternalSyncRunRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncReportService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncRunService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncRunStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncSourceSystem;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.info.BuildProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * Every read is a recorded attempt; only a new content hash keeps a new revision, and a reshaped or
 * failed read changes none (REQ-HANGAR-021…023, REQ-DATA-038).
 */
@SpringBootTest
class LoanerMatrixReaderIntegrationTest {

  private static final String ARTICLE_URL =
      "https://support.robertsspaceindustries.com/api/v2/help_center/en-us/articles/"
          + "360003093114.json";
  private static final String FIRST_ETAG = "W/\"first\"";
  private static final String SECOND_ETAG = "W/\"second\"";

  @Autowired private LoanerMatrixParser parser;
  @Autowired private LoanerMatrixRevisions revisions;
  @Autowired private SyncRunService syncRuns;
  @Autowired private SyncReportService report;
  @Autowired private CatalogueAdminLiveSync liveSync;
  @Autowired private MeterRegistry meterRegistry;
  @Autowired private ExternalSyncRunRepository runs;
  @Autowired private LoanerMatrixRevisionRepository revisionRepository;
  @Autowired private LoanerMatrixRowRepository rowRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private LoanerMatrixTextReads textReads;
  @Autowired private LoanerTextMappings mappings;
  @Autowired private LoanerMatrixOverviewService overviews;
  @Autowired private ShipTypeRepository shipTypeRepository;

  private MockRestServiceServer server;
  private LoanerMatrixReader reader;

  @BeforeEach
  void setUp() {
    clean();
    RestClient.Builder builder = RestClient.builder();
    server = MockRestServiceServer.bindTo(builder).build();
    LoanerArticleClient client =
        new LoanerArticleClient(
            builder,
            new LoanerMatrixProperties(
                "360003093114", Duration.ofDays(7), Duration.ofHours(12), true),
            meterRegistry,
            new StaticListableBeanFactory().getBeanProvider(BuildProperties.class));
    client.initClient();
    reader =
        new LoanerMatrixReader(
            client,
            parser,
            revisions,
            syncRuns,
            report,
            liveSync,
            meterRegistry,
            Clock.systemUTC());
  }

  @AfterEach
  void tearDown() {
    clean();
  }

  @Test
  void theFirstReadKeepsARevisionWithEveryRowAndReportsEachAsAdded() throws IOException {
    expectArticle(null, FIRST_ETAG, "2026-11-12T17:18:59Z", recordedBody());

    LoanerMatrixReadResultDto result = reader.read();

    assertThat(result.outcome()).isEqualTo(LoanerMatrixReadOutcome.NEW_REVISION);
    assertThat(result.rows()).isEqualTo(10);
    assertThat(result.stamp())
        .isEqualTo("Last Updated: November 12th, 2026 | 4.10.3-live.13165946");
    LoanerMatrixRevision revision =
        revisionRepository.findFirstByOrderByFirstReadAtDesc().orElseThrow();
    assertThat(revision.getEtag()).isEqualTo(FIRST_ETAG);
    assertThat(revision.getContentHash()).hasSize(64);
    assertThat(revision.getRawBody()).isEqualTo(recordedBody());
    List<LoanerMatrixRow> rows = rowRepository.findByRevisionIdOrderByPosition(revision.getId());
    assertThat(rows).hasSize(10);
    assertThat(rows.get(2).text())
        .isEqualTo(new LoanerMatrixRowText("Hull D, E", List.of("Hull C", "Arrow"), false));
    assertThat(rows.get(4).text())
        .isEqualTo(new LoanerMatrixRowText("Mantis", List.of("Guardian QI"), true));
    ExternalSyncRun attempt = latestAttempt();
    assertThat(attempt.getStatus()).isEqualTo(SyncRunStatus.SUCCESS);
    assertThat(attempt.getFetched()).isEqualTo(10);
    assertThat(attempt.getApplied()).isEqualTo(10);
    assertThat(events("LOANER_ROW_ADDED")).isEqualTo(10);
    assertThat(events("SYNC_RUN_SUMMARY")).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM audit_event WHERE event_type = 'CATALOGUE_SYNC_RUN_FINISHED'"
                    + " AND subject_id = ? AND details LIKE '%source=RSI%'",
                Long.class, attempt.getId()))
        .isEqualTo(1L);
    server.verify();
  }

  @Test
  void aReadAfterTheFirstIsConditionalAndA304IsUnchanged() throws IOException {
    expectArticle(null, FIRST_ETAG, "2026-11-12T17:18:59Z", recordedBody());
    reader.read();
    LoanerMatrixRevision first =
        revisionRepository.findFirstByOrderByFirstReadAtDesc().orElseThrow();
    server.reset();
    server
        .expect(requestTo(ARTICLE_URL))
        .andExpect(header(HttpHeaders.IF_NONE_MATCH, FIRST_ETAG))
        .andRespond(withStatus(HttpStatus.NOT_MODIFIED));

    LoanerMatrixReadResultDto result = reader.read();

    assertThat(result.outcome()).isEqualTo(LoanerMatrixReadOutcome.UNCHANGED);
    assertThat(result.revisionId()).isEqualTo(first.getId());
    assertThat(newestRevision()).as("no new revision").isEqualTo(first.getId());
    assertThat(revisionRepository.findById(first.getId()).orElseThrow().getLastReadAt())
        .isAfter(first.getLastReadAt());
    assertThat(latestAttempt().getStatus()).isEqualTo(SyncRunStatus.UNCHANGED);
    server.verify();
  }

  @Test
  void aNewUpdateTimeWithTheSameContentIsNoNewRevision() throws IOException {
    expectArticle(null, FIRST_ETAG, "2026-11-12T17:18:59Z", recordedBody());
    UUID first = reader.read().revisionId();
    server.reset();
    expectArticle(FIRST_ETAG, SECOND_ETAG, "2026-11-20T09:00:00Z", recordedBody());

    LoanerMatrixReadResultDto result = reader.read();

    assertThat(result.outcome()).isEqualTo(LoanerMatrixReadOutcome.UNCHANGED);
    assertThat(result.revisionId()).isEqualTo(first);
    assertThat(newestRevision()).as("no new revision").isEqualTo(first);
    assertThat(revisionRepository.findFirstByOrderByFirstReadAtDesc().orElseThrow().getEtag())
        .isEqualTo(SECOND_ETAG);
    assertThat(latestAttempt().getStatus()).isEqualTo(SyncRunStatus.UNCHANGED);
  }

  @Test
  void aNewContentHashKeepsASecondRevisionAndReportsWhatItAddsAndDrops() throws IOException {
    expectArticle(null, FIRST_ETAG, "2026-11-12T17:18:59Z", recordedBody());
    UUID first = reader.read().revisionId();
    server.reset();
    String changed = recordedBody().replace("<td>Hull C, Arrow</td>", "<td>Hull C</td>");
    expectArticle(FIRST_ETAG, SECOND_ETAG, "2026-11-20T09:00:00Z", changed);
    long addedBefore = events("LOANER_ROW_ADDED");

    LoanerMatrixReadResultDto result = reader.read();

    assertThat(result.outcome()).isEqualTo(LoanerMatrixReadOutcome.NEW_REVISION);
    assertThat(result.revisionId()).isNotEqualTo(first);
    assertThat(revisionRepository.findAllById(List.of(first, result.revisionId()))).hasSize(2);
    assertThat(events("LOANER_ROW_ADDED") - addedBefore).isEqualTo(1);
    assertThat(events("LOANER_ROW_DROPPED")).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT detail FROM external_sync_report WHERE source_system = 'RSI'"
                    + " AND event_type = 'LOANER_ROW_DROPPED'",
                String.class))
        .isEqualTo("loaners=Hull C, Arrow;marked=false");
    assertThat(latestAttempt().getStatus()).isEqualTo(SyncRunStatus.SUCCESS);
  }

  @Test
  void aKeptRevisionRegistersEachDistinctShipAndLoanerTextOnceAsOpen() throws IOException {
    expectArticle(null, FIRST_ETAG, "2026-11-12T17:18:59Z", recordedBody());

    reader.read();

    LoanerMatrixTextsDto texts = textReads.texts();
    assertThat(texts.texts())
        .filteredOn(text -> text.kind() == LoanerTextKind.SHIP)
        .extracting(LoanerMatrixTextDto::text)
        .containsExactlyInAnyOrder(
            "600i Explorer and Executive",
            "Carrack w/ C8X / Carrack Expedition w/C8X",
            "Hull D, E",
            "Idris-M & P",
            "Mantis",
            "Nautilus",
            "Pulse (+ LX)",
            "SRV",
            "S-65 Stingray",
            "X1 (+ Velocity, Force)");
    assertThat(texts.texts())
        .filteredOn(text -> text.kind() == LoanerTextKind.LOANER)
        .extracting(LoanerMatrixTextDto::text)
        .containsExactlyInAnyOrder(
            "325a",
            "Mustang Alpha",
            "C8X Pisces Expedition",
            "Hull C",
            "Arrow",
            "Constellation Andromeda",
            "F7C-M Super Hornet",
            "Guardian QI",
            "Polaris",
            "Mole",
            "Starfarer");
    assertThat(texts.texts()).allMatch(text -> text.status() == LoanerTextStatus.OPEN);
    assertThat(texts.counts()).isEqualTo(new LoanerTextCountsDto(21, 0, 0, 0));
  }

  @Test
  void aConfirmedMappingHoldsForALaterRevisionAndOnlyItsNewTextsWait() throws IOException {
    expectArticle(null, FIRST_ETAG, "2026-11-12T17:18:59Z", recordedBody());
    reader.read();
    ShipType nautilus = shipType("Reader test Nautilus");
    LoanerMatrixTextDto shipText = text(LoanerTextKind.SHIP, "Nautilus");
    mappings.map(shipText.id(), shipText.version(), List.of(nautilus.getId()));
    server.reset();
    String changed =
        recordedBody().replace("</tbody>", "<tr><td>Odin</td><td>Idris-P</td></tr></tbody>");
    expectArticle(FIRST_ETAG, SECOND_ETAG, "2026-11-20T09:00:00Z", changed);

    reader.read();

    assertThat(text(LoanerTextKind.SHIP, "Nautilus").status())
        .isEqualTo(LoanerTextStatus.CONFIRMED);
    assertThat(text(LoanerTextKind.SHIP, "Odin").status()).isEqualTo(LoanerTextStatus.OPEN);
    assertThat(text(LoanerTextKind.LOANER, "Idris-P").status()).isEqualTo(LoanerTextStatus.OPEN);
    assertThat(overviews.overview().openTexts())
        .extracting(LoanerMatrixTextDto::text)
        .doesNotContain("Nautilus")
        .contains("Odin", "Idris-P");
  }

  @Test
  void aReshapedBodyChangesNothingAndThePartialAttemptNamesTheRule() throws IOException {
    expectArticle(null, FIRST_ETAG, "2026-11-12T17:18:59Z", recordedBody());
    UUID first = reader.read().revisionId();
    server.reset();
    expectArticle(FIRST_ETAG, SECOND_ETAG, "2026-11-20T09:00:00Z", "<p>The matrix moved.</p>");
    double reshapedBefore = reshapedCount();

    LoanerMatrixReadResultDto result = reader.read();

    assertThat(result.outcome()).isEqualTo(LoanerMatrixReadOutcome.RESHAPED);
    assertThat(newestRevision()).as("no new revision").isEqualTo(first);
    assertThat(revisionRepository.findFirstByOrderByFirstReadAtDesc().orElseThrow().getEtag())
        .isEqualTo(FIRST_ETAG);
    assertThat(latestAttempt().getStatus()).isEqualTo(SyncRunStatus.PARTIAL);
    assertThat(
            jdbc.queryForObject(
                "SELECT detail FROM external_sync_report WHERE source_system = 'RSI'"
                    + " AND event_type = 'LOANER_MATRIX_RESHAPED'",
                String.class))
        .isEqualTo("reason=NO_TABLE");
    assertThat(reshapedCount() - reshapedBefore).isEqualTo(1);
  }

  @Test
  void aReshapedOrFailedReadNeverAppliesAndLeavesTheAppliedRevisionInForce() throws IOException {
    expectArticle(null, FIRST_ETAG, "2026-11-12T17:18:59Z", recordedBody());
    reader.read();
    textReads.texts().texts().forEach(text -> mappings.ignore(text.id(), text.version()));
    List<UUID> applied = applications();
    assertThat(applied)
        .as("the revision applies once its last text is resolved")
        .containsExactly(
            revisionRepository.findFirstByOrderByFirstReadAtDesc().orElseThrow().getId());
    server.reset();
    expectArticle(FIRST_ETAG, SECOND_ETAG, "2026-11-20T09:00:00Z", "<p>The matrix moved.</p>");

    reader.read();
    server.reset();
    server.expect(requestTo(ARTICLE_URL)).andRespond(withServerError());
    assertThatThrownBy(() -> reader.read()).isInstanceOf(LoanerArticleReadException.class);

    assertThat(applications()).isEqualTo(applied);
  }

  @Test
  void aFailedReadIsRecordedAsFailedAndChangesNothing() throws IOException {
    expectArticle(null, FIRST_ETAG, "2026-11-12T17:18:59Z", recordedBody());
    UUID first = reader.read().revisionId();
    server.reset();
    server.expect(requestTo(ARTICLE_URL)).andRespond(withServerError());

    assertThatThrownBy(() -> reader.read()).isInstanceOf(LoanerArticleReadException.class);

    assertThat(newestRevision()).as("no new revision").isEqualTo(first);
    assertThat(latestAttempt().getStatus()).isEqualTo(SyncRunStatus.FAILED);
  }

  /**
   * Reads the id of the newest kept revision.
   *
   * @return the id of the revision the latest kept read wrote
   */
  private UUID newestRevision() {
    return revisionRepository.findFirstByOrderByFirstReadAtDesc().orElseThrow().getId();
  }

  private void expectArticle(String ifNoneMatch, String etag, String updatedAt, String body) {
    HttpHeaders headers = new HttpHeaders();
    headers.setETag(etag);
    var expectation = server.expect(requestTo(ARTICLE_URL));
    if (ifNoneMatch == null) {
      expectation.andExpect(headerDoesNotExist(HttpHeaders.IF_NONE_MATCH));
    } else {
      expectation.andExpect(header(HttpHeaders.IF_NONE_MATCH, ifNoneMatch));
    }
    String envelope =
        JsonMapper.builder()
            .build()
            .writeValueAsString(
                Map.of(
                    "article", Map.of("updated_at", updatedAt, "locale", "en-us", "body", body)));
    expectation.andRespond(withSuccess(envelope, MediaType.APPLICATION_JSON).headers(headers));
  }

  private List<UUID> applications() {
    return jdbc.queryForList(
        "SELECT revision_id FROM loaner_matrix_application ORDER BY applied_at", UUID.class);
  }

  private ExternalSyncRun latestAttempt() {
    return runs.findBySourceSystemOrderByStartedAtDesc(SyncSourceSystem.RSI, PageRequest.of(0, 1))
        .getFirst();
  }

  private long events(String type) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT count(*) FROM external_sync_report WHERE source_system = 'RSI'"
                + " AND event_type = ?",
            Long.class,
            type));
  }

  private double reshapedCount() {
    Counter counter =
        meterRegistry
            .find(CatalogueMetricNames.EXTERNAL_FETCH_ERRORS)
            .tag(CatalogueMetricNames.TAG_SOURCE, CatalogueMetricNames.SOURCE_RSI)
            .tag(MetricNames.TAG_REASON, CatalogueMetricNames.REASON_RESHAPED)
            .counter();
    return counter == null ? 0 : counter.count();
  }

  private LoanerMatrixTextDto text(LoanerTextKind kind, String text) {
    return textReads.texts().texts().stream()
        .filter(candidate -> candidate.kind() == kind && candidate.text().equals(text))
        .findFirst()
        .orElseThrow();
  }

  private ShipType shipType(String name) {
    ShipType shipType = new ShipType();
    shipType.setName(name);
    shipType.setP4kUuid(UUID.randomUUID());
    return shipTypeRepository.saveAndFlush(shipType);
  }

  private void clean() {
    jdbc.update("DELETE FROM loaner_matrix_text");
    jdbc.update("DELETE FROM ship_type WHERE name LIKE 'Reader test %'");
    jdbc.update("DELETE FROM loaner_matrix_revision");
    jdbc.update("DELETE FROM external_sync_report WHERE source_system = 'RSI'");
    jdbc.update("DELETE FROM external_sync_run WHERE source_system = 'RSI'");
  }

  private String recordedBody() throws IOException {
    try (InputStream in =
        getClass().getResourceAsStream("/catalogue/loaner/rsi-loaner-article-body.html")) {
      return new String(Objects.requireNonNull(in).readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
