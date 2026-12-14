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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The lifecycle of the review cases an APPLY settles itself (REQ-P4K-016): a run closes an open
 * case it no longer finds as {@code RESOLVED} and reopens such a case once it finds it again; an
 * admin's decision is never reopened. A case about a row that carries no GUID of its own has a
 * name-based UUID of a stable key as its GUID; a ship case keeps its record's GUID (REQ-P4K-050).
 */
@Component
@RequiredArgsConstructor
public class P4kRunResolvedCases {

  private final P4kReviewCaseRepository caseRepository;

  /**
   * One case a run found.
   *
   * @param guid the case GUID
   * @param reason the reason
   */
  public record Found(@NotNull UUID guid, @NotNull P4kReviewReason reason) {}

  /**
   * Derives the stable GUID of a case from its key.
   *
   * @param key the stable key, prefixed by its owner
   * @return a name-based UUID of the key
   */
  @NotNull
  public static UUID caseGuid(@NotNull String key) {
    return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
  }

  /**
   * Settles the cases of the given reasons with one read: a case a run closed is opened again when
   * this run found it once more, and an open case this run did not find is closed as {@code
   * RESOLVED}.
   *
   * @param kind the kind
   * @param reasons the reasons the caller owns
   * @param found the cases this run found
   * @param now the run time, stamped on the closed cases
   */
  public void settle(
      @NotNull P4kKind kind,
      @NotNull List<P4kReviewReason> reasons,
      @NotNull Set<Found> found,
      @NotNull Instant now) {
    settleWithin(kind, reasons, found, _ -> true, now);
  }

  /**
   * Settles the cases of one kind's records after its pass: the cases the run raised stay or
   * reopen, the others close; a partial kind settles only the GUIDs it lists (REQ-P4K-006,
   * REQ-P4K-016).
   *
   * @param kind the kind
   * @param reasons the reasons the caller owns
   * @param records the kind's records of the catalogue
   * @param complete whether the catalogue lists the kind completely
   * @param context the run
   */
  public void settleRun(
      @NotNull P4kKind kind,
      @NotNull List<P4kReviewReason> reasons,
      @NotNull List<? extends P4kRecord> records,
      boolean complete,
      @NotNull P4kImportContext context) {
    Set<Found> found =
        context.getReport().reviews().stream()
            .filter(finding -> finding.kind() == kind)
            .map(finding -> new Found(finding.guid(), finding.reason()))
            .collect(Collectors.toUnmodifiableSet());
    Predicate<UUID> evaluated;
    if (complete) {
      evaluated = _ -> true;
    } else {
      Set<UUID> listed =
          records.stream()
              .map(P4kRecord::parsedGuid)
              .filter(Objects::nonNull)
              .collect(Collectors.toUnmodifiableSet());
      evaluated = listed::contains;
    }
    settleWithin(kind, reasons, found, evaluated, context.getNow());
  }

  /**
   * Settles the cases of the given reasons as {@link #settle} does, but only those whose GUID the
   * run evaluated; a case of a record a partial catalogue left out stays as it is (REQ-P4K-006).
   *
   * @param kind the kind
   * @param reasons the reasons the caller owns
   * @param found the cases this run found
   * @param evaluated whether the run evaluated the record of a case GUID
   * @param now the run time, stamped on the closed cases
   */
  public void settleWithin(
      @NotNull P4kKind kind,
      @NotNull List<P4kReviewReason> reasons,
      @NotNull Set<Found> found,
      @NotNull Predicate<UUID> evaluated,
      @NotNull Instant now) {
    settleCases(
        caseRepository.findByKindAndReasonIn(kind, reasons),
        found,
        reviewCase -> evaluated.test(reviewCase.getGuid()),
        now);
  }

  /**
   * Settles stored cases as {@link #settle} does, but only those the run evaluated: a closed case
   * the run found again opens, an open case it did not find closes as {@code RESOLVED}.
   *
   * @param cases the stored cases
   * @param found the cases this run found
   * @param evaluated whether the run evaluated a case's subject
   * @param now the run time, stamped on the closed cases
   */
  public void settleCases(
      @NotNull Collection<P4kReviewCase> cases,
      @NotNull Set<Found> found,
      @NotNull Predicate<P4kReviewCase> evaluated,
      @NotNull Instant now) {
    for (P4kReviewCase reviewCase : cases) {
      if (reviewCase.isShipRepairPending() || !evaluated.test(reviewCase)) {
        continue;
      }
      boolean foundAgain = found.contains(new Found(reviewCase.getGuid(), reviewCase.getReason()));
      if (foundAgain && reviewCase.getResolution() == P4kReviewResolution.RESOLVED) {
        reviewCase.setStatus(P4kReviewStatus.OPEN);
        reviewCase.setResolution(null);
        reviewCase.setResolvedAt(null);
      } else if (!foundAgain && reviewCase.getStatus() == P4kReviewStatus.OPEN) {
        reviewCase.setStatus(P4kReviewStatus.REVIEWED);
        reviewCase.setResolution(P4kReviewResolution.RESOLVED);
        reviewCase.setResolvedAt(now);
      }
    }
  }
}
