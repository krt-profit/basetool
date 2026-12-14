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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes what an APPLY's corrections overlay found (REQ-P4K-091): the raw value each correction
 * met, the run that applied it, the raw value a first application stands against, and the
 * correction each {@code CORRECTION_*} case is about. A PREVIEW writes nothing.
 */
@Component
@RequiredArgsConstructor
public class P4kCorrectionRunSettlement {

  private final P4kReviewCaseRepository reviewCaseRepository;

  /**
   * Settles the overlay's outcomes of an APPLY after its review findings are stored.
   *
   * @param result the overlay's result
   * @param runId the APPLY's run
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void settle(@NotNull P4kCorrectionOverlay.Result result, @NotNull UUID runId) {
    Map<UUID, UUID> correctionByCase = new HashMap<>();
    Set<P4kKind> kinds = new HashSet<>();
    for (P4kCorrectionOverlay.Outcome outcome : result.outcomes()) {
      P4kCorrection correction = outcome.correction();
      correction.setLastSeenRawValue(outcome.seenRaw());
      if (outcome.applied()) {
        correction.setLastAppliedRunId(runId);
        if (correction.getRawValue() == null) {
          correction.setRawValue(outcome.seenRaw());
        }
      }
      if (outcome.caseGuid() != null) {
        correctionByCase.put(outcome.caseGuid(), correction.getId());
        kinds.add(correction.getKind());
      }
    }
    if (correctionByCase.isEmpty()) {
      return;
    }
    for (P4kReviewCase reviewCase :
        reviewCaseRepository.findByKindInAndGuidIn(kinds, correctionByCase.keySet())) {
      reviewCase.setCorrectionId(correctionByCase.get(reviewCase.getGuid()));
    }
  }
}
