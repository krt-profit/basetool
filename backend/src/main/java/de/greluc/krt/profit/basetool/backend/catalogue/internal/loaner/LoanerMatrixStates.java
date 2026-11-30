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

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Reads the {@link LoanerMatrixState} from the kept revisions and their applications
 * (REQ-HANGAR-031). The newest kept revision is pending while it was never applied and no rollback
 * set it aside (REQ-HANGAR-039); it waits while a text of it is open, or while it drops more than
 * half of the rows of the revision in force.
 */
@Component
@RequiredArgsConstructor
class LoanerMatrixStates {

  private final LoanerMatrixRevisionRepository revisions;
  private final LoanerMatrixApplicationRepository applications;
  private final LoanerMatrixResolver resolver;

  /**
   * Reads the matrix as it stands.
   *
   * @return the revision in force and the pending one
   */
  @NotNull
  LoanerMatrixState current() {
    LoanerMatrixState.InForce inForce =
        applications
            .findFirstByOrderByAppliedAtDesc()
            .map(application ->
                new LoanerMatrixState.InForce(
                    application,
                    revisions.findById(application.getRevisionId()).orElseThrow(),
                    resolver.resolve(application.getRevisionId())))
            .orElse(null);
    LoanerMatrixState.Pending pending =
        revisions
            .findFirstByOrderByFirstReadAtDesc()
            .filter(newest -> newest.getSetAsideAt() == null)
            .filter(newest -> !applications.existsByRevisionId(newest.getId()))
            .map(newest -> pending(newest, inForce))
            .orElse(null);
    return new LoanerMatrixState(inForce, pending);
  }

  /**
   * Reads the pending revision against the one in force.
   *
   * @param revision the newest kept revision, never applied
   * @param inForce the revision in force, or {@code null}
   * @return the pending revision with its diff and why it waits
   */
  private @NotNull LoanerMatrixState.Pending pending(
      @NotNull LoanerMatrixRevision revision, LoanerMatrixState.@Nullable InForce inForce) {
    ResolvedLoanerMatrix matrix = resolver.resolve(revision.getId());
    List<LoanerMatrixRowText> before = inForce == null ? List.of() : inForce.matrix().texts();
    LoanerRowDiff diff = LoanerRowDiff.of(before, matrix.texts());
    return new LoanerMatrixState.Pending(revision, matrix, diff, reason(matrix, diff, inForce));
  }

  /**
   * Tells why a pending revision waits.
   *
   * @param matrix its reading
   * @param diff what it adds and drops
   * @param inForce the revision in force, or {@code null}
   * @return {@link LoanerWaitingReason#OPEN_TEXTS} while a text is open, else {@link
   *     LoanerWaitingReason#ROW_THRESHOLD} past the half-rows threshold, else {@code null}
   */
  private static @Nullable LoanerWaitingReason reason(
      @NotNull ResolvedLoanerMatrix matrix,
      @NotNull LoanerRowDiff diff,
      LoanerMatrixState.@Nullable InForce inForce) {
    if (matrix.openTexts() > 0) {
      return LoanerWaitingReason.OPEN_TEXTS;
    }
    if (inForce != null && 2L * diff.dropped().size() > inForce.revision().getRowCount()) {
      return LoanerWaitingReason.ROW_THRESHOLD;
    }
    return null;
  }
}
