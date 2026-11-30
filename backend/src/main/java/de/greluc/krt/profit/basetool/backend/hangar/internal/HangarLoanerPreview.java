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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrants;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerImpact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerImpactPreview;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeavesMissionsObserver;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerPlan.EndedLoaner;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The dry run of a candidate loaner matrix reading (REQ-HANGAR-037): the reconciler's own
 * computation ({@link LoanerPlanner}) against every member it may touch, counted instead of
 * applied, with the removed loaners a mission unit carries. Nothing is stored or written.
 */
@Component
@RequiredArgsConstructor
public class HangarLoanerPreview implements LoanerImpactPreview {

  private final LoanerPlanner planner;
  private final ShipLeavesMissionsObserver shipLeavesMissionsObserver;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull LoanerImpact preview(@NotNull LoanerGrants candidate) {
    LoanerPlan plan = planner.plan(planner.affectedMembers(candidate), candidate);
    if (plan.isEmpty()) {
      return LoanerImpact.NONE;
    }
    int assigned =
        shipLeavesMissionsObserver.countAssigned(
            plan.removed().stream().map(EndedLoaner::shipId).toList());
    return new LoanerImpact(
        plan.members().size(), plan.added().size(), plan.removed().size(), assigned);
  }
}
