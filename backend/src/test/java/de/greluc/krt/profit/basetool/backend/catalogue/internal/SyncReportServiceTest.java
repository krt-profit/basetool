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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.livesync.api.AdminDashboardLiveSync;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/** Unit tests for {@link SyncReportService}. */
@ExtendWith(MockitoExtension.class)
class SyncReportServiceTest {

  @Mock private ExternalSyncReportRepository repository;

  @Mock private AdminDashboardLiveSync adminDashboardLiveSync;

  @Mock private ExternalSyncRunRepository runRepository;
  @Spy private SyncRunProgress progress = new SyncRunProgress();

  @Spy private MeterRegistry meterRegistry = new SimpleMeterRegistry();

  @Mock private AuditRecorder auditRecorder;

  @InjectMocks private SyncReportService service;

  @Test
  void beginRun_returnsAFreshNonNullId() {
    UUID a = service.beginRun();
    UUID b = service.beginRun();
    assertNotNull(a);
    assertNotEquals(a, b, "each run gets a distinct id");
  }

  @Test
  void logCommodityEvent_persistsScwikiCommodityRowWithGivenFields() {
    UUID runId = UUID.randomUUID();
    UUID externalUuid = UUID.randomUUID();

    service.logCommodityEvent(
        runId, SyncEventType.CREATED_WIKI_ONLY, externalUuid, "Bluemoon Fungus", "no UEX match");

    ArgumentCaptor<ExternalSyncReport> saved = ArgumentCaptor.forClass(ExternalSyncReport.class);
    verify(repository).save(saved.capture());
    ExternalSyncReport row = saved.getValue();
    assertEquals(runId, row.getRunId());
    assertEquals(SyncSourceSystem.SCWIKI, row.getSourceSystem());
    assertEquals(SyncEventType.CREATED_WIKI_ONLY, row.getEventType());
    assertEquals("commodity", row.getAggregate());
    assertEquals(externalUuid, row.getExternalUuid());
    assertEquals("Bluemoon Fungus", row.getExternalName());
    assertEquals("no UEX match", row.getDetail());
    assertNotNull(row.getRanAt());
    assertEquals(
        1.0d,
        meterRegistry
            .get(CatalogueMetricNames.SYNC_EVENTS)
            .tags(
                CatalogueMetricNames.TAG_SOURCE,
                SyncSourceSystem.SCWIKI.name(),
                MetricNames.TAG_EVENT_TYPE,
                SyncEventType.CREATED_WIKI_ONLY.name())
            .counter()
            .count());
  }

  @Test
  void replaceUexFindings_dropsTheFindingsOfThatKindBeforeItStoresTheNewOnes() {
    UUID runId = UUID.randomUUID();

    service.replaceUexFindings(
        runId,
        SyncEventType.UNKNOWN_TERMINAL,
        "commodity_price",
        List.of(new SyncFinding("Terminal 9999", "terminal=9999;prices=2")));

    InOrder order = inOrder(repository);
    order
        .verify(repository)
        .deleteFindings(SyncSourceSystem.UEX, SyncEventType.UNKNOWN_TERMINAL, "commodity_price");
    ArgumentCaptor<ExternalSyncReport> saved = ArgumentCaptor.forClass(ExternalSyncReport.class);
    order.verify(repository).save(saved.capture());
    assertEquals(runId, saved.getValue().getRunId());
    assertEquals(SyncSourceSystem.UEX, saved.getValue().getSourceSystem());
    assertEquals("Terminal 9999", saved.getValue().getExternalName());
    assertEquals("terminal=9999;prices=2", saved.getValue().getDetail());
  }

  @Test
  void logUexEvent_persistsUexRowWithGivenFields() {
    UUID runId = UUID.randomUUID();

    service.logUexEvent(
        runId, SyncEventType.SYNC_RUN_SUMMARY, "game_item", null, null, "categories=1, upserted=1");

    ArgumentCaptor<ExternalSyncReport> saved = ArgumentCaptor.forClass(ExternalSyncReport.class);
    verify(repository).save(saved.capture());
    ExternalSyncReport row = saved.getValue();
    assertEquals(runId, row.getRunId());
    assertEquals(SyncSourceSystem.UEX, row.getSourceSystem());
    assertEquals(SyncEventType.SYNC_RUN_SUMMARY, row.getEventType());
    assertEquals("game_item", row.getAggregate());
    assertNull(row.getExternalUuid());
    assertNull(row.getExternalName());
    assertEquals("categories=1, upserted=1", row.getDetail());
    assertNotNull(row.getRanAt());
  }

  @Test
  void logRsiEvent_persistsTheLoanerMatrixFindingUnderTheRsiSource() {
    UUID runId = UUID.randomUUID();

    service.logRsiEvent(
        runId, SyncEventType.LOANER_ROW_ADDED, "Hull D, E", "loaners=Hull C, Arrow;marked=false");

    ArgumentCaptor<ExternalSyncReport> saved = ArgumentCaptor.forClass(ExternalSyncReport.class);
    verify(repository).save(saved.capture());
    ExternalSyncReport row = saved.getValue();
    assertEquals(runId, row.getRunId());
    assertEquals(SyncSourceSystem.RSI, row.getSourceSystem());
    assertEquals(SyncEventType.LOANER_ROW_ADDED, row.getEventType());
    assertEquals("loaner_matrix", row.getAggregate());
    assertNull(row.getExternalUuid());
    assertEquals("Hull D, E", row.getExternalName());
    assertEquals("loaners=Hull C, Arrow;marked=false", row.getDetail());
  }

  @Test
  void logP4kDisagreement_recordsADifferingValue_andIgnoresAnEqualOrAbsentOne() {
    UUID runId = UUID.randomUUID();
    UUID guid = UUID.randomUUID();

    boolean differing =
        service.logP4kDisagreement(
            SyncSourceSystem.UEX, runId, "manufacturer", guid, "name", "Aegis", "Aegis UEX ");
    boolean equalIgnoringCase =
        service.logP4kDisagreement(
            SyncSourceSystem.UEX, runId, "manufacturer", guid, "name", "Aegis", "aegis");
    boolean absent =
        service.logP4kDisagreement(
            SyncSourceSystem.SCWIKI, runId, "manufacturer", guid, "name", "Aegis", " ");

    assertEquals(List.of(true, false, false), List.of(differing, equalIgnoringCase, absent));
    ArgumentCaptor<ExternalSyncReport> saved = ArgumentCaptor.forClass(ExternalSyncReport.class);
    verify(repository).save(saved.capture());
    ExternalSyncReport row = saved.getValue();
    assertEquals(SyncSourceSystem.UEX, row.getSourceSystem());
    assertEquals(SyncEventType.P4K_DISAGREEMENT, row.getEventType());
    assertEquals(guid, row.getExternalUuid());
    assertEquals("column=name;stored=Aegis;source=Aegis UEX", row.getDetail());
  }

  @Test
  void pruneRuns_deletesEverythingOutsideTheKeepSet() {
    List<UUID> kept = List.of(UUID.randomUUID(), UUID.randomUUID());
    when(repository.findRecentRunIds(eq(SyncSourceSystem.SCWIKI), any(Pageable.class)))
        .thenReturn(kept);
    when(repository.deleteBySourceAndRunIdNotIn(SyncSourceSystem.SCWIKI, kept)).thenReturn(7);

    service.pruneRuns(SyncSourceSystem.SCWIKI);

    verify(repository)
        .findRecentRunIds(
            eq(SyncSourceSystem.SCWIKI), eq(PageRequest.of(0, SyncReportService.RUNS_TO_KEEP)));
    verify(repository).deleteBySourceAndRunIdNotIn(SyncSourceSystem.SCWIKI, kept);
  }

  @Test
  void pruneRuns_skipsDelete_whenNoRunsExist() {
    when(repository.findRecentRunIds(any(), any(Pageable.class))).thenReturn(List.of());

    service.pruneRuns(SyncSourceSystem.SCWIKI);

    verify(repository, never()).deleteBySourceAndRunIdNotIn(any(), any());
  }

  @Test
  void deleteOlderThan_nullSource_usesCombinedDeleteAndReturnsCount() {
    when(repository.deleteByRanAtBefore(any())).thenReturn(3);

    int deleted = service.deleteOlderThan(null, 30);

    assertEquals(3, deleted);
    verify(repository).deleteByRanAtBefore(any());
    verify(repository, never()).deleteBySourceSystemAndRanAtBefore(any(), any());
  }

  @Test
  void deleteOlderThan_withSource_usesScopedDeleteAndReturnsCount() {
    when(repository.deleteBySourceSystemAndRanAtBefore(eq(SyncSourceSystem.UEX), any()))
        .thenReturn(5);

    int deleted = service.deleteOlderThan(SyncSourceSystem.UEX, 7);

    assertEquals(5, deleted);
    verify(repository).deleteBySourceSystemAndRanAtBefore(eq(SyncSourceSystem.UEX), any());
    verify(repository, never()).deleteByRanAtBefore(any());
  }

  @Test
  void deleteOlderThan_rejectsNonPositiveDaysWithoutTouchingRepository() {
    assertThrows(IllegalArgumentException.class, () -> service.deleteOlderThan(null, 0));

    verify(repository, never()).deleteByRanAtBefore(any());
    verify(repository, never()).deleteBySourceSystemAndRanAtBefore(any(), any());
  }

  @Test
  void findEvents_nullSource_usesCombinedQuery() {
    Page<ExternalSyncReport> empty = new PageImpl<>(List.of());
    when(repository.findAllByOrderByRanAtDesc(any(Pageable.class))).thenReturn(empty);

    service.findEvents(null, PageRequest.of(0, 50));

    verify(repository).findAllByOrderByRanAtDesc(any(Pageable.class));
    verify(repository, never()).findBySourceSystemOrderByRanAtDesc(any(), any());
  }

  @Test
  void findEvents_withSource_usesFilteredQuery() {
    Page<ExternalSyncReport> empty = new PageImpl<>(List.of());
    when(repository.findBySourceSystemOrderByRanAtDesc(eq(SyncSourceSystem.SCWIKI), any()))
        .thenReturn(empty);

    service.findEvents(SyncSourceSystem.SCWIKI, PageRequest.of(0, 50));

    verify(repository).findBySourceSystemOrderByRanAtDesc(eq(SyncSourceSystem.SCWIKI), any());
    verify(repository, never()).findAllByOrderByRanAtDesc(any());
  }

  @Test
  void runSummaries_countsEachRunOnceAndListsEverySource() {
    Instant now = Instant.parse("2026-11-02T12:00:00Z");
    UUID firstUexRun = UUID.randomUUID();
    UUID secondUexRun = UUID.randomUUID();
    when(repository.findRunFinishesSince(now.minus(Duration.ofDays(7))))
        .thenReturn(
            List.of(
                finish(SyncSourceSystem.UEX, firstUexRun, now.minus(Duration.ofDays(3))),
                finish(SyncSourceSystem.UEX, secondUexRun, now.minus(Duration.ofHours(2)))));
    when(repository.findLatestFinishPerSource())
        .thenReturn(
            List.of(
                latest(SyncSourceSystem.UEX, now.minus(Duration.ofHours(2))),
                latest(SyncSourceSystem.P4K, now.minus(Duration.ofDays(20)))));

    List<SyncRunSummaryDto> summaries = service.runSummaries(7, now);

    assertEquals(
        List.of(
            new SyncRunSummaryDto("UEX", 2, now.minus(Duration.ofHours(2))),
            new SyncRunSummaryDto("SCWIKI", 0, null),
            new SyncRunSummaryDto("P4K", 0, now.minus(Duration.ofDays(20))),
            new SyncRunSummaryDto("RSI", 0, null)),
        summaries);
  }

  @Test
  void runSummaries_countsTheRsiReadUnderItsOwnSweepAggregate() {
    Instant now = Instant.parse("2026-11-25T12:00:00Z");
    ExternalSyncRun read = new ExternalSyncRun();
    read.setId(UUID.randomUUID());
    read.setSourceSystem(SyncSourceSystem.RSI);
    read.setAggregate(SyncAggregate.LOANER_MATRIX);
    read.setStatus(SyncRunStatus.UNCHANGED);
    read.setStartedAt(now.minus(Duration.ofDays(1)));
    read.setFinishedAt(now.minus(Duration.ofDays(1)).plusSeconds(2));
    read.setSweepOutcome(SyncSweepOutcome.NOT_REQUIRED);
    lenient()
        .when(
            runRepository.findBySourceSystemOrderByStartedAtDesc(
                eq(SyncSourceSystem.RSI), any(Pageable.class)))
        .thenReturn(List.of(read));
    lenient()
        .when(
            runRepository.findBySourceSystemAndAggregateAndStatusInOrderByFinishedAtDesc(
                eq(SyncSourceSystem.RSI), eq(SyncAggregate.LOANER_MATRIX), any(), any()))
        .thenReturn(List.of(read));
    lenient()
        .when(
            runRepository.countBySourceSystemAndAggregateAndStartedAtGreaterThanEqual(
                SyncSourceSystem.RSI, SyncAggregate.LOANER_MATRIX, now.minus(Duration.ofDays(7))))
        .thenReturn(1L);

    SyncRunSummaryDto rsi = service.runSummaries(7, now).getLast();

    assertEquals("RSI", rsi.sourceSystem());
    assertEquals(1, rsi.runs());
    assertEquals(read.getFinishedAt(), rsi.lastCompleteAt());
    assertEquals("UNCHANGED", rsi.lastStatus());
  }

  @Test
  void runSummaries_rejectsNonPositiveRangeWithoutTouchingRepository() {
    assertThrows(IllegalArgumentException.class, () -> service.runSummaries(0, Instant.now()));

    verify(repository, never()).findRunFinishesSince(any());
  }

  @Test
  void pruneRuns_announcesTheFinishedRunToTheAdminDashboard() {
    when(repository.findRecentRunIds(any(), any(Pageable.class))).thenReturn(List.of());

    service.pruneRuns(SyncSourceSystem.UEX);

    verify(adminDashboardLiveSync).syncStatusChanged();
  }

  private static ExternalSyncReportRepository.SourceFinish latest(
      SyncSourceSystem source, Instant finishedAt) {
    return new ExternalSyncReportRepository.SourceFinish() {
      @Override
      public SyncSourceSystem getSourceSystem() {
        return source;
      }

      @Override
      public Instant getFinishedAt() {
        return finishedAt;
      }
    };
  }

  private static ExternalSyncReportRepository.RunFinish finish(
      SyncSourceSystem source, UUID runId, Instant finishedAt) {
    return new ExternalSyncReportRepository.RunFinish() {
      @Override
      public SyncSourceSystem getSourceSystem() {
        return source;
      }

      @Override
      public UUID getRunId() {
        return runId;
      }

      @Override
      public Instant getFinishedAt() {
        return finishedAt;
      }
    };
  }
}
