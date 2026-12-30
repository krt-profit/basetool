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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kReviewCase;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kReviewCaseRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kReviewReason;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kRunResolvedCases;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes what an APPLY's corrections overlay found (REQ-P4K-092, REQ-P4K-094, REQ-P4K-098): the raw
 * value each correction met, the run that applied it, the raw value a first application stands
 * against, the correction each correction case is about, and the state of the correction and scmdb
 * cases. A case a run closed opens again when the run finds it once more; an open case the run did
 * not find closes as {@code RESOLVED}, unless its correction rests. A PREVIEW writes nothing.
 */
@Component
@RequiredArgsConstructor
public class P4kCorrectionRunSettlement {

  private final P4kReviewCaseRepository reviewCaseRepository;
  private final P4kRunResolvedCases resolvedCases;

  /**
   * Settles the overlay's outcomes of an APPLY after its review findings are stored.
   *
   * @param result the overlay's result
   * @param runId the APPLY's run
   * @param now the run time, stamped on the closed cases
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void settle(
      @NotNull P4kCorrectionOverlay.Result result, @NotNull UUID runId, @NotNull Instant now) {
    for (P4kCorrectionOverlay.Outcome outcome : result.outcomes()) {
      P4kCorrection correction = outcome.correction();
      correction.setLastSeenRawValue(outcome.seenRaw());
      if (outcome.applied()) {
        correction.setLastAppliedRunId(runId);
        correction.setPlacementPath(outcome.placementPath());
        correction.setReplacementPending(
            outcome.effect() == P4kCorrectionOverlay.Effect.SUPERSEDED);
        if (correction.getRawValue() == null) {
          correction.setRawValue(outcome.seenRaw());
        }
      }
    }
    Set<P4kRunResolvedCases.Found> found = new HashSet<>();
    for (P4kCorrectionOverlay.ReportRow row : result.report()) {
      UUID caseGuid = row.caseGuid();
      if (caseGuid != null && row.reason() != null) {
        found.add(new P4kRunResolvedCases.Found(caseGuid, row.reason()));
      }
    }
    Map<UUID, UUID> correctionByCase = result.caseCorrections();
    Set<UUID> resting = new HashSet<>();
    result.resting().forEach(correction -> resting.add(correction.getId()));
    List<P4kReviewCase> cases =
        reviewCaseRepository.findByReasonIn(P4kReviewReason.CORRECTION_REASONS);
    for (P4kReviewCase reviewCase : cases) {
      UUID correctionId = correctionByCase.get(reviewCase.getGuid());
      if (correctionId != null) {
        reviewCase.setCorrectionId(correctionId);
      }
    }
    resolvedCases.settleCases(
        cases,
        found,
        reviewCase ->
            reviewCase.getCorrectionId() == null || !resting.contains(reviewCase.getCorrectionId()),
        now);
  }
}
