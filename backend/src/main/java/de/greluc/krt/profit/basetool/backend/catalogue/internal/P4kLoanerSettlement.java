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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PendingConceptMarks;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Settles the catalogue trigger of a P4K APPLY after its commit (REQ-P4K-081, REQ-HANGAR-036,
 * ADR-0421): one short transaction takes the loaner-grants lock exclusively, moves the concept
 * marks the APPLY left pending with their consequences and reconciles the affected members' loaners
 * from the committed state ({@link P4kConceptMarks#settlePending()}), then records {@code
 * CATALOGUE_P4K_LOANERS_SETTLED} with the loaner totals. The loaner observers hear the concept
 * types whose grants changed since the snapshot read right before the APPLY ({@link
 * #beforeApply()}, REQ-HANGAR-013), and the loaner pages refresh only when that snapshot changed
 * (REQ-HANGAR-040).
 *
 * <p>The lock comes after the APPLY's commit and before the settlement's first ship-type write, the
 * order of every catalogue trigger, so a concept-ship override that holds the lock and waits for a
 * ship-type row the APPLY wrote ends with the APPLY's commit, and the settlement then waits for the
 * override. A failed settlement leaves the committed APPLY and its pending marks as they are; it is
 * logged and counted, and the daily loaner repair run settles them ({@link #settlePending()}).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class P4kLoanerSettlement implements PendingConceptMarks {

  private final TransactionTemplate transactions;
  private final LoanerGrantsLock grantsLock;
  private final P4kConceptMarks conceptMarks;
  private final P4kPendingConceptMarkRepository pending;
  private final P4kImportRunRepository runs;
  private final AuditRecorder auditRecorder;
  private final P4kApplyMetrics metrics;

  /**
   * Reads what the catalogue holds for the loaners right before an APPLY, which its settlement
   * compares with what the APPLY leaves; called outside a transaction, before the APPLY's.
   *
   * @return the concept-ship grants and every ship type as the loaner pages show it
   */
  public @NotNull LoanerCatalogueSnapshot beforeApply() {
    return Objects.requireNonNull(transactions.execute(_ -> grantsLock.read()));
  }

  /**
   * Settles an APPLY right after its commit, under the actor of the APPLY; called outside a
   * transaction. Never throws: a failure is logged and counted, and the pending marks wait for the
   * daily loaner repair run.
   *
   * @param runId the committed APPLY's run
   * @param buildVersion the APPLY's Build version, the audit event's label, or {@code null} to read
   *     the run's
   * @param before the snapshot {@link #beforeApply()} read
   */
  public void afterApply(
      @NotNull UUID runId, @Nullable String buildVersion, @NotNull LoanerCatalogueSnapshot before) {
    try {
      transactions.executeWithoutResult(_ -> {
        lockSince(runId, before);
        record(SettledBy.APPLY, runId, buildVersion, conceptMarks.settlePending());
      });
      metrics.countSettlement(SettledBy.APPLY, true);
    } catch (RuntimeException e) {
      metrics.countSettlement(SettledBy.APPLY, false);
      log.error(
          "Settling the concept marks and loaners of P4K run {} failed; the daily loaner repair run"
              + " settles them.",
          runId,
          e);
    }
  }

  @Override
  public boolean settlePending() {
    if (!pending.anyPending()) {
      return false;
    }
    boolean settled;
    try {
      settled = Boolean.TRUE.equals(transactions.execute(_ -> settleWhatIsStillPending()));
    } catch (RuntimeException e) {
      metrics.countSettlement(SettledBy.REPAIR, false);
      throw e;
    }
    if (settled) {
      metrics.countSettlement(SettledBy.REPAIR, true);
    }
    return settled;
  }

  /**
   * Takes the loaner-grants lock for an APPLY's settlement with the snapshot it compares with: the
   * one before the APPLY, or none while an earlier APPLY's marks still wait, since the snapshot
   * before this APPLY does not cover that one's changes. Only an APPLY notes marks, one at a time
   * under the {@code SyncCoordinator} lock its settlement still holds, so reading them before the
   * lock misses no earlier run's mark.
   *
   * @param runId the committed APPLY's run
   * @param before the snapshot before the APPLY
   */
  private void lockSince(@NotNull UUID runId, @NotNull LoanerCatalogueSnapshot before) {
    if (pending.anyNotedByOtherRun(runId)) {
      grantsLock.lockWithoutStart();
    } else {
      grantsLock.lockSince(before);
    }
  }

  /**
   * Takes the loaner-grants lock and settles the pending marks, unless an APPLY's own settlement
   * took them while the lock was awaited. The repair cannot tell the grants before the APPLY whose
   * marks it settles, so the loaner observers hear every concept type.
   *
   * @return whether marks were still pending under the lock
   */
  private boolean settleWhatIsStillPending() {
    grantsLock.lockWithoutStart();
    if (!pending.anyPending()) {
      return false;
    }
    P4kConceptMarks.Settled settled = conceptMarks.settlePending();
    record(SettledBy.REPAIR, settled.runId(), null, settled);
    return true;
  }

  /**
   * Records one settlement with its loaner totals.
   *
   * @param source who settled
   * @param runId the run the event names, or {@code null} when none is known
   * @param buildVersion the run's Build version, or {@code null} to read it
   * @param settled what the settlement did
   */
  private void record(
      @NotNull SettledBy source,
      @Nullable UUID runId,
      @Nullable String buildVersion,
      @NotNull P4kConceptMarks.Settled settled) {
    String label =
        buildVersion != null || runId == null
            ? buildVersion
            : runs.findById(runId).map(P4kImportRun::getBuildVersion).orElse(null);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_P4K_LOANERS_SETTLED,
        runId,
        label,
        null,
        settled
            .loaners()
            .addTo(AuditDetails.of("settledBy", source.name()).with("marks", settled.marks())));
  }
}
