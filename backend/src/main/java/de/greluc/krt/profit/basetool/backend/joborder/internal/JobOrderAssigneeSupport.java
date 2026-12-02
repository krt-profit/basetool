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

package de.greluc.krt.profit.basetool.backend.joborder.internal;

import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyService;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lets a new assignee's Staffel follow them into the order's support (REQ-ORDERS-080): when exactly
 * one of the active units the assignee directly belongs to is a Staffel that may support the order,
 * that Staffel becomes an active supporter.
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class JobOrderAssigneeSupport {
  private final OrgUnitMembershipRepository memberships;
  private final OrgUnitRepository units;
  private final ProfitHierarchyService hierarchy;
  private final JobOrderParticipationCommands participations;
  private final JobOrderAutoEnrollmentMetrics metrics;

  /**
   * Enrolls the assignee's one supporting-eligible Staffel; none or several leave the support as it
   * is, and an active order is required.
   *
   * <p>A supporting-eligible Staffel is an eligible Profit Staffel other than the responsible unit,
   * whether or not it already supports the order, so a Staffel already supporting it counts towards
   * "several" and is never joined by a second one.
   *
   * @param order the order the caller holds under the shared hierarchy lock and its row lock, with
   *     a valid responsibility
   * @param assigneeId the account just added as an assignee
   */
  void follow(@NotNull JobOrder order, @NotNull UUID assigneeId) {
    if (!order.getStatus().isActive()) {
      return;
    }
    Set<UUID> eligible = hierarchy.eligibleUnitIds();
    List<UUID> ownEligible =
        memberships.findActiveOrgUnitIdsByUserId(assigneeId).stream()
            .filter(eligible::contains)
            .toList();
    List<OrgUnit> staffeln =
        units.findAllById(ownEligible).stream()
            .filter(unit -> JobOrderSupportService.eligible(order, unit, eligible))
            .toList();
    if (staffeln.size() == 1
        && participations.enrollForAssignee(order, staffeln.getFirst(), assigneeId)) {
      metrics.staffelEnrolled();
    }
  }
}
