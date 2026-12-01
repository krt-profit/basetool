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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncCoordinator;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import de.greluc.krt.profit.basetool.backend.service.RecordingTransactionManager;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** "Read now" reads at once, is refused while a sync runs and is audited (REQ-HANGAR-025). */
@ExtendWith(MockitoExtension.class)
class LoanerMatrixReadNowTest {

  private static final UUID REVISION = UUID.fromString("5d1b4a52-38e3-4c6c-8d6f-3a2d0b1c9e70");

  @Mock private LoanerMatrixReader reader;
  @Mock private AuditRecorder auditRecorder;

  private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
  private final SyncCoordinator coordinator = new SyncCoordinator(1_000);
  private LoanerMatrixReadNow readNow;

  @BeforeEach
  void setUp() {
    readNow =
        new LoanerMatrixReadNow(
            reader,
            coordinator,
            new TaskMetrics(metrics),
            auditRecorder,
            new RecordingTransactionManager());
  }

  @Test
  void aReadNowReadsTheArticleAndAuditsItsOutcomeUnderTheRevision() {
    when(reader.read())
        .thenReturn(
            new LoanerMatrixReadResultDto(
                LoanerMatrixReadOutcome.UNCHANGED, REVISION, "Last Updated: x", 52));

    LoanerMatrixReadResultDto result = readNow.readNow();

    assertThat(result.outcome()).isEqualTo(LoanerMatrixReadOutcome.UNCHANGED);
    ArgumentCaptor<AuditDetails> details = ArgumentCaptor.forClass(AuditDetails.class);
    verify(auditRecorder)
        .record(
            eq(CatalogueAuditEventType.CATALOGUE_LOANER_MATRIX_READ_REQUESTED),
            eq(REVISION),
            eq("Last Updated: x"),
            isNull(),
            details.capture());
    assertThat(details.getValue().toString())
        .contains("outcome=UNCHANGED")
        .contains("revision=" + REVISION)
        .contains("rows=52");
    assertThat(executions(MetricNames.OUTCOME_SUCCESS)).isEqualTo(1);
  }

  @Test
  void aFailedReadAnswersFailedAndIsCountedAsAFailedJob() {
    when(reader.read()).thenThrow(new LoanerArticleReadException("down", null));

    LoanerMatrixReadResultDto result = readNow.readNow();

    assertThat(result).isEqualTo(LoanerMatrixReadResultDto.without(LoanerMatrixReadOutcome.FAILED));
    ArgumentCaptor<AuditDetails> details = ArgumentCaptor.forClass(AuditDetails.class);
    verify(auditRecorder)
        .record(
            eq(CatalogueAuditEventType.CATALOGUE_LOANER_MATRIX_READ_REQUESTED),
            isNull(),
            isNull(),
            isNull(),
            details.capture());
    assertThat(details.getValue().toString()).isEqualTo("outcome=FAILED");
    assertThat(executions(MetricNames.OUTCOME_FAILURE)).isEqualTo(1);
  }

  @Test
  void aReadNowWhileASyncRunsIsRefusedAndNothingIsRead() throws InterruptedException {
    CountDownLatch holding = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Thread holder =
        Thread.ofVirtual()
            .start(() ->
                coordinator.runExclusively(
                    "UEX",
                    () -> {
                      holding.countDown();
                      try {
                        release.await();
                      } catch (InterruptedException _) {
                        Thread.currentThread().interrupt();
                      }
                    }));
    holding.await();
    try {
      assertThatThrownBy(() -> readNow.readNow()).isInstanceOf(BusinessConflictException.class);
    } finally {
      release.countDown();
      holder.join();
    }

    verify(reader, never()).read();
    verify(auditRecorder, never()).record(any(), any(), any(), any(), any());
  }

  private double executions(String outcome) {
    Counter counter =
        metrics
            .find(MetricNames.SCHEDULED_JOB_EXECUTIONS)
            .tag(MetricNames.TAG_JOB, ScheduledJob.LOANER_MATRIX_SYNC.label())
            .tag(MetricNames.TAG_OUTCOME, outcome)
            .counter();
    return counter == null ? 0 : counter.count();
  }
}
