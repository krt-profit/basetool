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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncCoordinator;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * An administrator's "read now" of the RSI loaner article: read conditionally like the schedule,
 * refused while a sync or import holds the {@link SyncCoordinator}, and audited with its outcome
 * (REQ-HANGAR-025).
 */
@Slf4j
@Service
public class LoanerMatrixReadNow {

  /** The holder name the {@link SyncCoordinator} logs. */
  static final String LOCK_LABEL = "RSI loaner matrix read now";

  private final LoanerMatrixReader reader;
  private final SyncCoordinator syncCoordinator;
  private final TaskMetrics taskMetrics;
  private final AuditRecorder auditRecorder;
  private final TransactionTemplate transaction;

  /**
   * Creates the service.
   *
   * @param reader runs the read as a recorded attempt
   * @param syncCoordinator the lock every catalogue sync and import holds
   * @param taskMetrics records the read under {@link ScheduledJob#LOANER_MATRIX_SYNC}
   * @param auditRecorder records the administrator's act
   * @param transactionManager opens the audit event's transaction
   */
  public LoanerMatrixReadNow(
      @NotNull LoanerMatrixReader reader,
      @NotNull SyncCoordinator syncCoordinator,
      @NotNull TaskMetrics taskMetrics,
      @NotNull AuditRecorder auditRecorder,
      @NotNull PlatformTransactionManager transactionManager) {
    this.reader = reader;
    this.syncCoordinator = syncCoordinator;
    this.taskMetrics = taskMetrics;
    this.auditRecorder = auditRecorder;
    this.transaction = new TransactionTemplate(transactionManager);
  }

  /**
   * Reads the article at once.
   *
   * @return what the read came to; a failed read is {@link LoanerMatrixReadOutcome#FAILED}
   * @throws BusinessConflictException when a sync or import holds the {@link SyncCoordinator}
   */
  public @NotNull LoanerMatrixReadResultDto readNow() {
    AtomicReference<LoanerMatrixReadResultDto> result = new AtomicReference<>();
    boolean ran = syncCoordinator.tryRunExclusively(LOCK_LABEL, () -> result.set(readCounted()));
    if (!ran) {
      throw new BusinessConflictException(
          "A catalogue sync or import is running; read the loaner matrix once it has finished.");
    }
    LoanerMatrixReadResultDto outcome = Objects.requireNonNull(result.get());
    transaction.executeWithoutResult(_ -> audit(outcome));
    return outcome;
  }

  private @NotNull LoanerMatrixReadResultDto readCounted() {
    AtomicReference<LoanerMatrixReadResultDto> read = new AtomicReference<>();
    try {
      taskMetrics.recordCountingRethrow(
          ScheduledJob.LOANER_MATRIX_SYNC,
          () -> {
            LoanerMatrixReadResultDto outcome = reader.read();
            read.set(outcome);
            return outcome.rows();
          });
      return Objects.requireNonNull(read.get());
    } catch (LoanerArticleReadException failure) {
      log.warn("RSI loaner article read now failed: {}", failure.getMessage());
      return LoanerMatrixReadResultDto.without(LoanerMatrixReadOutcome.FAILED);
    }
  }

  private void audit(@NotNull LoanerMatrixReadResultDto outcome) {
    AuditDetails details = AuditDetails.of("outcome", outcome.outcome());
    if (outcome.revisionId() != null) {
      details = details.with("revision", outcome.revisionId()).with("rows", outcome.rows());
    }
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_LOANER_MATRIX_READ_REQUESTED,
        outcome.revisionId(),
        outcome.stamp(),
        null,
        details);
  }
}
