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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueAdminLiveSync;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncAggregate;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncReportService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncRunService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncSourceSystem;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;

/**
 * Runs one read of the RSI loaner article as a recorded attempt of {@link SyncSourceSystem#RSI} /
 * {@link SyncAggregate#LOANER_MATRIX} (REQ-HANGAR-021…023).
 *
 * <p>A {@code 304} or a body with the newest revision's hash is {@code UNCHANGED}, a new hash a
 * {@code SUCCESS} with a new revision, a reshaped body {@code PARTIAL} and a failed read {@code
 * FAILED}; the last two change no revision. The caller holds the {@code SyncCoordinator} lock.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoanerMatrixReader {

  private final LoanerArticleClient client;
  private final LoanerMatrixParser parser;
  private final LoanerMatrixRevisions revisions;
  private final SyncRunService syncRuns;
  private final SyncReportService report;
  private final CatalogueAdminLiveSync liveSync;
  private final MeterRegistry meterRegistry;
  private final Clock clock = Clock.systemUTC();

  /**
   * Reads the article once and records the attempt; the open matrix pages hear of it either way.
   *
   * @return what the read came to
   * @throws LoanerArticleReadException when the article could not be read; the attempt is recorded
   *     as {@code FAILED} first
   */
  public @NotNull LoanerMatrixReadResultDto read() {
    AtomicReference<LoanerMatrixReadResultDto> result = new AtomicReference<>();
    try {
      syncRuns.run(
          SyncSourceSystem.RSI,
          SyncAggregate.LOANER_MATRIX,
          null,
          () -> {
            LoanerMatrixReadResultDto outcome = readWithinAttempt();
            result.set(outcome);
            return outcome.rows();
          });
    } finally {
      liveSync.loanerMatrixChanged();
    }
    LoanerMatrixReadResultDto outcome = Objects.requireNonNull(result.get());
    log.info("RSI loaner article read: {}", outcome.outcome());
    return outcome;
  }

  private @NotNull LoanerMatrixReadResultDto readWithinAttempt() {
    UUID runId = report.beginRun();
    Instant readAt = clock.instant();
    LoanerArticleResponse response = client.fetch(revisions.latestEtag());
    return switch (response) {
      case LoanerArticleResponse.NotModified _ -> {
        report.recordFetch(0, 0, true);
        LoanerMatrixReadResultDto unchanged = revisions.confirmUnchanged(readAt, runId);
        report.recordApplied(0);
        yield unchanged;
      }
      case LoanerArticleResponse.Fetched fetched ->
          switch (parser.parse(fetched.body())) {
            case LoanerMatrixParse.Reshaped reshaped -> refuse(runId, reshaped.reason());
            case LoanerMatrixParse.Parsed parsed -> keep(fetched, parsed, readAt, runId);
          };
    };
  }

  private @NotNull LoanerMatrixReadResultDto keep(
      @NotNull LoanerArticleResponse.Fetched fetched,
      @NotNull LoanerMatrixParse.Parsed parsed,
      @NotNull Instant readAt,
      @NotNull UUID runId) {
    int rows = parsed.rows().size();
    report.recordFetch(rows, rows, true);
    LoanerMatrixReadResultDto kept = revisions.keep(fetched, parsed, readAt, runId);
    report.recordApplied(kept.outcome() == LoanerMatrixReadOutcome.NEW_REVISION ? rows : 0);
    return kept;
  }

  private @NotNull LoanerMatrixReadResultDto refuse(
      @NotNull UUID runId, @NotNull LoanerMatrixReshape reason) {
    log.warn("RSI loaner article read refused a reshaped body: {}", reason);
    report.recordFetch(0, 0, false);
    revisions.reportReshaped(runId, reason);
    meterRegistry
        .counter(
            CatalogueMetricNames.EXTERNAL_FETCH_ERRORS,
            CatalogueMetricNames.TAG_SOURCE,
            CatalogueMetricNames.SOURCE_RSI,
            MetricNames.TAG_REASON,
            CatalogueMetricNames.REASON_RESHAPED)
        .increment();
    return LoanerMatrixReadResultDto.without(LoanerMatrixReadOutcome.RESHAPED);
  }
}
