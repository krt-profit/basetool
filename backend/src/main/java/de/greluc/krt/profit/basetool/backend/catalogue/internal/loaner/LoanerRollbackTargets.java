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

import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Which kept revisions an administrator may put in force again (REQ-HANGAR-039): any but the one in
 * force and the pending one, whose texts are all resolved. The pending revision applies by its own
 * rules (REQ-HANGAR-031).
 */
@Component
@RequiredArgsConstructor
class LoanerRollbackTargets {

  private final LoanerMatrixRevisionRepository revisions;
  private final LoanerMatrixRowRepository rows;
  private final LoanerMatrixResolver resolver;

  /**
   * Reads a revision to put in force again.
   *
   * @param state the matrix as it stands
   * @param revisionId the revision the administrator chose
   * @return the revision with its reading through the current mappings
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no revision has the
   *     id
   * @throws BusinessConflictException when the revision is in force, pending, or has an open text
   */
  @NotNull
  Target require(@NotNull LoanerMatrixState state, @NotNull UUID revisionId) {
    LoanerMatrixRevision revision =
        Entities.require(revisions.findById(revisionId), "Loaner matrix revision not found");
    if (!candidate(state, revisionId)) {
      throw new BusinessConflictException(
          "The loaner matrix revision is in force or pending and cannot be applied again.");
    }
    ResolvedLoanerMatrix matrix = resolver.resolve(revisionId);
    if (matrix.openTexts() > 0) {
      throw new BusinessConflictException(
          "A text of the loaner matrix revision is open, so it cannot be applied again.");
    }
    return new Target(revision, matrix);
  }

  /**
   * Picks the revisions an administrator may put in force again out of listed ones.
   *
   * @param state the matrix as it stands
   * @param listed the listed revisions
   * @return the ones that may be applied again
   */
  @NotNull
  @Unmodifiable
  Set<UUID> applicable(@NotNull LoanerMatrixState state, @NotNull Collection<UUID> listed) {
    Set<UUID> candidates =
        listed.stream().filter(id -> candidate(state, id)).collect(Collectors.toSet());
    if (candidates.isEmpty()) {
      return Set.of();
    }
    Set<UUID> open = rows.findRevisionsWithOpenTexts(candidates);
    return candidates.stream()
        .filter(id -> !open.contains(id))
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Whether a revision is neither in force nor pending.
   *
   * @param state the matrix as it stands
   * @param revisionId the revision
   * @return {@code true} when it may be applied again once its texts are resolved
   */
  private static boolean candidate(@NotNull LoanerMatrixState state, @NotNull UUID revisionId) {
    LoanerMatrixState.InForce inForce = state.inForce();
    LoanerMatrixState.Pending pending = state.pending();
    return !(inForce != null && Objects.equals(inForce.revision().getId(), revisionId))
        && !(pending != null && Objects.equals(pending.revision().getId(), revisionId));
  }

  /**
   * A revision to put in force again.
   *
   * @param revision the kept revision to put in force again
   * @param matrix its reading through the current mappings, every text resolved
   */
  record Target(@NotNull LoanerMatrixRevision revision, @NotNull ResolvedLoanerMatrix matrix) {}
}
