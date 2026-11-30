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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerImpactPreview;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The dry run of putting a revision other than the one in force in force (REQ-HANGAR-037,
 * REQ-HANGAR-039): the reconciler's computation evaluated against the candidate under the current
 * mappings and pair overrides and compared with the members' loaners now, for the line „Wirkung" of
 * a waiting revision and the danger confirmation of a rollback. Nothing is stored or written.
 */
@Service
@RequiredArgsConstructor
public class LoanerRevisionImpacts {

  private final LoanerMatrixStates states;
  private final LoanerRollbackTargets rollbackTargets;
  private final LoanerPairOverrideRepository overrides;
  private final ShipTypeRepository shipTypes;
  private final LoanerImpactPreview impactPreview;
  private final Clock clock = Clock.systemUTC();

  /**
   * Computes what putting an earlier kept revision in force again would do now.
   *
   * @param revisionId the revision the administrator is about to apply again
   * @return the members touched, the loaners added and removed and the removed assigned ones
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no revision has the
   *     id
   * @throws de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException when the
   *     revision is in force, pending, or has an open text
   */
  @Transactional(readOnly = true)
  public @NotNull LoanerImpactDto rollback(@NotNull UUID revisionId) {
    return of(rollbackTargets.require(states.current(), revisionId).matrix());
  }

  /**
   * Computes what putting a revision in force would do now, inside the caller's transaction.
   *
   * @param candidate the revision's reading through the current mappings
   * @return the dry run, labelled with the time it was computed
   */
  @NotNull
  LoanerImpactDto of(@NotNull ResolvedLoanerMatrix candidate) {
    return LoanerImpactDto.of(
        impactPreview.preview(LoanerGrantRule.of(candidate, overrides.active(), shipTypes)),
        clock.instant());
  }
}
