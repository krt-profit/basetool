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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.JobOrderAuditEventType;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderAssignee;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderAuditLabel;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderRepository;
import de.greluc.krt.profit.basetool.backend.joborder.api.events.JobOrderNotices;
import de.greluc.krt.profit.basetool.backend.joborder.api.events.JobOrderNotices.AssignmentCause;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adds an assignee entry to a locked order together with its notice, its audit event and the
 * Staffel that follows the assignee (REQ-ORDERS-043, REQ-ORDERS-047, REQ-ORDERS-080).
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class JobOrderAssigneeEntries {
  private final JobOrderRepository orders;
  private final OrgUnitMembershipRepository memberships;
  private final AuditRecorder audit;
  private final JobOrderChangeEffects effects;
  private final JobOrderAssigneeSupport support;

  /**
   * Tells whether the account already has an assignee entry on the order.
   *
   * @param order the order with its assignees
   * @param userId the account
   * @return {@code true} when an entry names the account
   */
  static boolean assigned(@NotNull JobOrder order, @NotNull UUID userId) {
    return order.getAssignees().stream()
        .anyMatch(entry -> entry.getUser() != null && entry.getUser().getId().equals(userId));
  }

  /**
   * Adds the account as an assignee, tells them unless they are the actor, audits the entry and
   * lets their one eligible Staffel follow them into the support.
   *
   * @param order the order the caller holds under the shared hierarchy lock and its row lock, with
   *     a valid responsibility
   * @param user an active account without an entry on the order
   * @param actor who assigned the account, or whose decision made the money fact effective
   * @param cause the money fact of an automatic assignment, or {@code null} when the actor assigned
   *     the account
   * @return the saved order
   */
  @NotNull
  JobOrder add(
      @NotNull JobOrder order,
      @NotNull User user,
      @NotNull ActorRef actor,
      @Nullable AssignmentCause cause) {
    UUID userId = user.getId();
    order.addAssignee(JobOrderAssignee.builder().user(user).build());
    JobOrder saved = orders.saveAndFlush(order);
    if (!userId.equals(actor.id())) {
      effects.publish(
          JobOrderNotices.assigneeAdded(
              saved.getId(), saved.getDisplayId(), saved.getHandle(), userId, actor, cause));
    }
    boolean external = isExternal(saved, userId);
    AuditDetails details = AuditDetails.of("assignee", userId);
    if (cause != null) {
      audit.record(
          JobOrderAuditEventType.JOB_ORDER_ASSIGNEE_AUTO_ADDED,
          saved.getId(),
          JobOrderAuditLabel.of(saved),
          userId,
          details.with("cause", cause.name()).with("external", external));
    } else {
      audit.record(
          external
              ? JobOrderAuditEventType.JOB_ORDER_EXTERNAL_ASSIGNEE_ADDED
              : JobOrderAuditEventType.JOB_ORDER_ASSIGNEE_ADDED,
          saved.getId(),
          JobOrderAuditLabel.of(saved),
          userId,
          details);
    }
    support.follow(saved, userId);
    return saved;
  }

  /**
   * Decides whether {@code userId} is an external assignee of the order: not a direct member of its
   * processing unit (REQ-ORDERS-047).
   *
   * @param order the order
   * @param userId the assignee
   * @return {@code true} iff the order has a processing unit the user is no direct member of
   */
  boolean isExternal(@NotNull JobOrder order, @NotNull UUID userId) {
    OrgUnit responsible = order.getResponsibleOrgUnit();
    return responsible != null
        && !memberships.existsByIdUserIdAndIdOrgUnitId(userId, responsible.getId());
  }
}
