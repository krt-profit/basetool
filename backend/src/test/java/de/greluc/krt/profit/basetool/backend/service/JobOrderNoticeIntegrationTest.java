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

package de.greluc.krt.profit.basetool.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.Role;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.joborder.api.events.JobOrderNotices;
import de.greluc.krt.profit.basetool.backend.joborder.api.events.JobOrderUpdatedByRequesterEvent;
import de.greluc.krt.profit.basetool.backend.kernel.OrgUnitKind;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.notification.api.Notification;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationContextRole;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationDto;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationRepository;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationService;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NotificationRevision;
import de.greluc.krt.profit.basetool.backend.notification.api.events.OrgUnitRef;
import de.greluc.krt.profit.basetool.backend.notification.internal.NotificationCreationService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipId;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

/**
 * The job-order notices end to end against Postgres (REQ-ORDERS-041…044, REQ-NOTIF-017): the seeded
 * rules reach the leadership of the right unit, a member only while they hold {@code KRT Member};
 * an assignment is cleared for the one member only, the closed order's earlier creation notices go,
 * and a need-change notice replaces only its recipient's unread one of the same type and order.
 * Runs in a rolled-back transaction.
 */
@SpringBootTest
@Transactional
class JobOrderNoticeIntegrationTest {

  private static final UUID LOGISTICIAN = UUID.fromString("44444444-4444-4444-4444-4444444470c1");
  private static final UUID ACTOR = UUID.fromString("44444444-4444-4444-4444-4444444470c2");
  private static final UUID ASSIGNEE = UUID.fromString("44444444-4444-4444-4444-4444444470c3");
  private static final UUID FORMER_LOGISTICIAN =
      UUID.fromString("44444444-4444-4444-4444-4444444470c4");
  private static final ActorRef ACTING = new ActorRef(ACTOR, "Ada");
  private static final OrgUnitRef IRIDIUM =
      new OrgUnitRef(Squadron.IRIDIUM_ID, OrgUnitKind.SQUADRON);

  @Autowired private NotificationCreationService creationService;
  @Autowired private NotificationRepository notificationRepository;
  @Autowired private NotificationService notificationService;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private OrgUnitMembershipRepository membershipRepository;

  private UUID orderId;

  @BeforeEach
  void seed() {
    orderId = UUID.randomUUID();
    Role krtMember = roleRepository.findByCode(Roles.KRT_MEMBER).orElseThrow();
    flaggedLogistician(user(LOGISTICIAN, "orders-logistician", Set.of(krtMember)));
    flaggedLogistician(user(FORMER_LOGISTICIAN, "orders-former-logistician", Set.of()));
    user(ACTOR, "orders-actor", Set.of());
    user(ASSIGNEE, "orders-assignee", Set.of());
  }

  private User user(UUID id, String name, Set<Role> roles) {
    User user = new User();
    user.setId(id);
    user.setUsername(name);
    user.setApprovalStatus(ApprovalStatus.ACTIVE);
    user.setInKeycloak(true);
    user.setRoles(new HashSet<>(roles));
    return userRepository.saveAndFlush(user);
  }

  private void flaggedLogistician(User user) {
    OrgUnitMembership membership = new OrgUnitMembership();
    membership.setId(new OrgUnitMembershipId(user.getId(), Squadron.IRIDIUM_ID));
    membership.setUser(user);
    membership.setLogistician(true);
    membership.setJoinedAt(Instant.now());
    membershipRepository.saveAndFlush(membership);
  }

  private List<NotificationType> inbox(UUID member) {
    return notificationRepository
        .findAllByRecipientUserId(member, PageRequest.of(0, 50))
        .map(Notification::getType)
        .getContent();
  }

  private static NoticeEvent responsibleChanged(UUID order) {
    return JobOrderNotices.needChanged(
        order,
        12,
        "Ada",
        Map.of(NotificationContextRole.RESPONSIBLE, IRIDIUM),
        new NotificationRevision(0, 1),
        ACTOR,
        null);
  }

  private static JobOrderUpdatedByRequesterEvent requesterChanged(UUID order) {
    return new JobOrderUpdatedByRequesterEvent(
        order, 12, "Ada", IRIDIUM, "IRI", null, null, ACTOR, new NotificationRevision(0, 1), null);
  }

  @Test
  void aFinishedOrderTellsTheLogisticianOfTheRequestingUnitButNotTheActor() {
    creationService.createFromEvent(
        JobOrderNotices.finished(
            orderId,
            12,
            "Ada",
            Map.of(NotificationContextRole.REQUESTING, IRIDIUM),
            "IRI",
            "COMPLETED",
            Set.of(),
            ACTOR,
            null));

    assertThat(inbox(LOGISTICIAN)).containsExactly(NotificationType.JOB_ORDER_FINISHED);
    assertThat(inbox(ACTOR)).isEmpty();
  }

  @Test
  void aFlaggedLogisticianWithoutKrtMemberIsNotTold() {
    creationService.createFromEvent(
        JobOrderNotices.finished(
            orderId,
            12,
            "Ada",
            Map.of(NotificationContextRole.REQUESTING, IRIDIUM),
            "IRI",
            "COMPLETED",
            Set.of(),
            ACTOR,
            null));

    assertThat(inbox(LOGISTICIAN)).containsExactly(NotificationType.JOB_ORDER_FINISHED);
    assertThat(inbox(FORMER_LOGISTICIAN)).isEmpty();
  }

  @Test
  void aDeletedOrderIsTaggedSoItsNoticeHasNoPageToLink() {
    creationService.createFromEvent(
        JobOrderNotices.finished(
            orderId,
            12,
            "Ada",
            Map.of(NotificationContextRole.REQUESTING, IRIDIUM),
            "IRI",
            "DELETED",
            Set.of(),
            ACTOR,
            null));

    assertThat(
            notificationRepository
                .findAllByRecipientUserId(LOGISTICIAN, PageRequest.of(0, 5))
                .getContent())
        .extracting(Notification::getEntityType)
        .containsExactly(JobOrderNotices.ENTITY_TYPE_DELETED);
  }

  @Test
  void anOrderWithoutAnyUnitOrAssigneeTellsNobodyAboutItsEnd() {
    creationService.createFromEvent(
        JobOrderNotices.finished(
            orderId, 12, "Ada", Map.of(), null, "REJECTED", Set.of(), ACTOR, null));

    assertThat(inbox(LOGISTICIAN)).isEmpty();
  }

  @Test
  void aReassignmentTellsTheNewUnitAndClearsTheEarlierCreationNotices() {
    notificationRepository.save(
        Notification.builder()
            .recipientUserId(LOGISTICIAN)
            .type(NotificationType.JOB_ORDER_CREATED)
            .entityType("JOB_ORDER")
            .entityId(orderId)
            .build());

    creationService.createFromEvent(
        JobOrderNotices.reassigned(
            orderId,
            12,
            "Ada",
            "KRT",
            "IRI",
            Map.of(NotificationContextRole.RESPONSIBLE, IRIDIUM),
            new NotificationRevision(0, 1),
            ACTOR));

    assertThat(inbox(LOGISTICIAN)).containsExactly(NotificationType.JOB_ORDER_REASSIGNED);
  }

  @Test
  void anAssignmentNotifiesTheAssigneeAndTheRemovalClearsItForThemOnly() {
    creationService.createFromEvent(
        JobOrderNotices.assigneeAdded(orderId, 12, "Ada", ASSIGNEE, ACTING, null));
    assertThat(inbox(ASSIGNEE)).containsExactly(NotificationType.JOB_ORDER_ASSIGNED);

    creationService.createFromEvent(JobOrderNotices.assigneeRemoved(orderId, ASSIGNEE, ACTING));

    assertThat(inbox(ASSIGNEE)).isEmpty();
  }

  @Test
  void aLoopOfResponsibleNeedChangesLeavesOneUnreadNoticePerRecipient() {
    for (int edit = 0; edit < 3; edit++) {
      assertThat(creationService.createFromEvent(responsibleChanged(orderId)))
          .as("members pushed the unread signal")
          .contains(LOGISTICIAN);
    }

    assertThat(inbox(LOGISTICIAN))
        .containsExactly(NotificationType.JOB_ORDER_UPDATED_BY_RESPONSIBLE);
  }

  @Test
  void aReadNeedChangeNoticeStaysBesideTheNewUnreadOne() {
    creationService.createFromEvent(responsibleChanged(orderId));
    notificationService.markAllRead(LOGISTICIAN);

    creationService.createFromEvent(responsibleChanged(orderId));

    assertThat(notificationService.listOwn(LOGISTICIAN, PageRequest.of(0, 50)).getContent())
        .extracting(NotificationDto::type, NotificationDto::read)
        .containsExactlyInAnyOrder(
            tuple(NotificationType.JOB_ORDER_UPDATED_BY_RESPONSIBLE.name(), true),
            tuple(NotificationType.JOB_ORDER_UPDATED_BY_RESPONSIBLE.name(), false));
  }

  @Test
  void aNeedChangeLeavesTheUnreadNoticeOfAnotherOrder() {
    UUID otherOrder = UUID.randomUUID();
    creationService.createFromEvent(responsibleChanged(otherOrder));

    creationService.createFromEvent(responsibleChanged(orderId));

    assertThat(notificationRepository.findAllByRecipientUserId(LOGISTICIAN, PageRequest.of(0, 50)))
        .extracting(Notification::getEntityId)
        .containsExactlyInAnyOrder(otherOrder, orderId);
  }

  @Test
  void requesterAndResponsibleNeedChangesCoalesceApart() {
    for (int edit = 0; edit < 2; edit++) {
      creationService.createFromEvent(requesterChanged(orderId));
      creationService.createFromEvent(responsibleChanged(orderId));
    }

    assertThat(inbox(LOGISTICIAN))
        .containsExactlyInAnyOrder(
            NotificationType.JOB_ORDER_UPDATED_BY_REQUESTER,
            NotificationType.JOB_ORDER_UPDATED_BY_RESPONSIBLE);
  }

  @Test
  void anAutomaticPromiseEndingNotifiesAnEligibleWriterAndDropsARolelessRecipient() {
    creationService.createFromEvent(
        JobOrderNotices.promisesEnded(
            orderId,
            12,
            "Ada",
            Set.of(LOGISTICIAN, ASSIGNEE),
            "Quantanium",
            JobOrderNotices.AutomaticEndingReason.ORDER_CHANGED,
            ACTING));

    assertThat(inbox(LOGISTICIAN)).containsExactly(NotificationType.JOB_ORDER_CLAIM_WITHDRAWN);
    assertThat(inbox(ASSIGNEE)).isEmpty();
  }
}
