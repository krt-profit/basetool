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

import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipantRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.events.MissionNotices;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionNeverEndedNoticeProducer;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionReminderNoticeProducer;
import de.greluc.krt.profit.basetool.backend.notification.api.Notification;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationRepository;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.notification.internal.NotificationCreationService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.MembershipRole;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipId;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * The mission notices end to end against Postgres (REQ-MISSION-021…029): the seeded rules resolve
 * the right members, the producers raise each reminder once, and a check-in clears one member's
 * notice only. The test runs in a rolled-back transaction, so nothing is delivered asynchronously.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class MissionNoticeIntegrationTest {

  private static final UUID OWNER = UUID.fromString("44444444-4444-4444-4444-4444444460c1");
  private static final UUID ALICE = UUID.fromString("44444444-4444-4444-4444-4444444460c2");
  private static final UUID BOB = UUID.fromString("44444444-4444-4444-4444-4444444460c3");
  private static final ActorRef ACTOR = new ActorRef(OWNER, "Owner");

  @Autowired private NotificationCreationService creationService;
  @Autowired private NotificationRepository notificationRepository;
  @Autowired private MissionReminderNoticeProducer reminderProducer;
  @Autowired private MissionNeverEndedNoticeProducer neverEndedProducer;
  @Autowired private MissionRepository missionRepository;
  @Autowired private MissionParticipantRepository participantRepository;
  @Autowired private SquadronRepository squadronRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private OrgUnitMembershipRepository membershipRepository;
  @Autowired private ApplicationEvents events;

  private Mission mission;

  @BeforeEach
  void seed() {
    User owner = user(OWNER, "mission-owner");
    User alice = user(ALICE, "mission-alice");
    User bob = user(BOB, "mission-bob");
    Squadron iridium = squadronRepository.findById(Squadron.IRIDIUM_ID).orElseThrow();
    mission = new Mission();
    mission.setOwningOrgUnit(iridium);
    mission.setName("Nachtflug");
    mission.setStatus("PLANNED");
    mission.setOwner(owner);
    mission.setMeetingTime(Instant.now().plus(Duration23h30m()));
    mission = missionRepository.saveAndFlush(mission);
    participant(alice, null);
    participant(bob, null);
    missionRepository.flush();
  }

  private static java.time.Duration Duration23h30m() {
    return java.time.Duration.ofHours(23).plusMinutes(30);
  }

  private User user(UUID id, String name) {
    User user = new User();
    user.setId(id);
    user.setUsername(name);
    user.setApprovalStatus(ApprovalStatus.ACTIVE);
    user.setInKeycloak(true);
    user.addRole(roleRepository.findByCode(Roles.KRT_MEMBER).orElseThrow());
    return userRepository.saveAndFlush(user);
  }

  private MissionParticipant participant(User user, Instant checkedIn) {
    MissionParticipant participant = new MissionParticipant();
    participant.setMission(mission);
    participant.setUser(user);
    participant.setStartTime(checkedIn);
    mission.addParticipant(participant);
    return participantRepository.saveAndFlush(participant);
  }

  private List<NotificationType> inbox(UUID member) {
    return notificationRepository
        .findAllByRecipientUserId(member, PageRequest.of(0, 50))
        .map(Notification::getType)
        .getContent();
  }

  @Test
  void aRescheduleNotifiesTheParticipantsButNotTheActor() {
    creationService.createFromEvent(
        MissionNotices.rescheduled(
            mission.getId(),
            mission.getName(),
            Instant.now(),
            Instant.now().plus(1, ChronoUnit.DAYS),
            ACTOR));

    assertThat(inbox(ALICE)).containsExactly(NotificationType.MISSION_RESCHEDULED);
    assertThat(inbox(BOB)).containsExactly(NotificationType.MISSION_RESCHEDULED);
    assertThat(inbox(OWNER)).isEmpty();
  }

  @Test
  void aNewRoutePlanReplacesTheUnreadNoticeOfTheSameRouteOnly() {
    UUID route = UUID.randomUUID();
    UUID otherRoute = UUID.randomUUID();
    creationService.createFromEvent(routePlanChanged(route, 1));
    creationService.createFromEvent(routePlanChanged(otherRoute, 2));
    creationService.createFromEvent(routePlanChanged(route, 3));

    assertThat(routeNotices(ALICE)).containsExactlyInAnyOrder(route, otherRoute);
    assertThat(routeNotices(BOB)).isEmpty();
    assertThat(routeNotices(OWNER)).isEmpty();
  }

  @Test
  void aReadRoutePlanNoticeStaysBesideTheNextOne() {
    UUID route = UUID.randomUUID();
    creationService.createFromEvent(routePlanChanged(route, 1));
    notificationRepository
        .findAllByRecipientUserId(ALICE, PageRequest.of(0, 50))
        .forEach(notice -> {
          notice.setRead(true);
          notificationRepository.saveAndFlush(notice);
        });
    creationService.createFromEvent(routePlanChanged(route, 1));

    assertThat(routeNotices(ALICE)).containsExactly(route, route);
  }

  private NoticeEvent routePlanChanged(UUID routeId, int position) {
    return MissionNotices.routePlanChanged(
        mission.getId(), mission.getName(), routeId, position, Set.of(ALICE, OWNER), ACTOR);
  }

  private List<UUID> routeNotices(UUID member) {
    return notificationRepository
        .findAllByRecipientUserId(member, PageRequest.of(0, 50))
        .filter(notice -> notice.getType() == NotificationType.MISSION_ROUTE_PLAN_CHANGED)
        .map(Notification::getEntityId)
        .toList();
  }

  @Test
  void visibilityChangesAndMembershipWithdrawalRestrictSubsequentNotices() {
    creationService.createFromEvent(
        MissionNotices.rescheduled(
            mission.getId(), mission.getName(), Instant.now(), Instant.now(), ACTOR));
    assertThat(inbox(ALICE)).containsExactly(NotificationType.MISSION_RESCHEDULED);
    assertThat(inbox(BOB)).containsExactly(NotificationType.MISSION_RESCHEDULED);

    UUID unitId = mission.getOwningOrgUnit().getId();
    OrgUnitMembership seat = new OrgUnitMembership();
    seat.setId(new OrgUnitMembershipId(ALICE, unitId));
    seat.setUser(userRepository.getReferenceById(ALICE));
    seat.setJoinedAt(Instant.now());
    seat.setRole(MembershipRole.MEMBER);
    membershipRepository.saveAndFlush(seat);
    mission.setIsInternal(true);
    missionRepository.saveAndFlush(mission);

    creationService.createFromEvent(
        MissionNotices.cancelled(mission.getId(), mission.getName(), ACTOR));
    assertThat(inbox(ALICE)).containsExactly(NotificationType.MISSION_CANCELLED);
    assertThat(inbox(BOB)).isEmpty();
    assertThat(reminderProducer.produce(Instant.now(), 100)).isEqualTo(1);

    mission = missionRepository.findById(mission.getId()).orElseThrow();
    mission.setOwningOrgUnit(
        OrgUnitFixtures.persistedSquadron(squadronRepository, "Other notice unit", "ON", null));
    missionRepository.saveAndFlush(mission);
    creationService.createFromEvent(
        MissionNotices.cancelled(mission.getId(), mission.getName(), ACTOR));
    assertThat(inbox(ALICE)).isEmpty();

    mission = missionRepository.findById(mission.getId()).orElseThrow();
    mission.setOwningOrgUnit(squadronRepository.getReferenceById(unitId));
    missionRepository.saveAndFlush(mission);
    membershipRepository.delete(seat);
    membershipRepository.flush();
    creationService.createFromEvent(
        MissionNotices.cancelled(mission.getId(), mission.getName(), ACTOR));
    assertThat(inbox(ALICE)).isEmpty();

    User bob = userRepository.findById(BOB).orElseThrow();
    bob.removeRole(Roles.KRT_MEMBER);
    bob.addRole(roleRepository.findByCode(Roles.BANK_EMPLOYEE).orElseThrow());
    userRepository.saveAndFlush(bob);
    mission = missionRepository.findById(mission.getId()).orElseThrow();
    mission.setIsInternal(false);
    missionRepository.saveAndFlush(mission);
    creationService.createFromEvent(
        MissionNotices.cancelled(mission.getId(), mission.getName(), ACTOR));
    assertThat(inbox(ALICE)).containsExactly(NotificationType.MISSION_CANCELLED);
    assertThat(inbox(BOB)).isEmpty();
  }

  @Test
  void aSecondRescheduleReplacesTheFirstSoOnlyTheLatestChangeStays() {
    for (int i = 0; i < 2; i++) {
      creationService.createFromEvent(
          MissionNotices.rescheduled(
              mission.getId(), mission.getName(), Instant.now(), Instant.now(), ACTOR));
    }

    assertThat(inbox(ALICE)).containsExactly(NotificationType.MISSION_RESCHEDULED);
  }

  @Test
  void aCancellationNotifiesTheParticipantsAndClearsTheirRescheduleNotice() {
    creationService.createFromEvent(
        MissionNotices.rescheduled(
            mission.getId(), mission.getName(), Instant.now(), Instant.now(), ACTOR));

    creationService.createFromEvent(
        MissionNotices.cancelled(mission.getId(), mission.getName(), ACTOR));

    assertThat(inbox(ALICE)).containsExactly(NotificationType.MISSION_CANCELLED);
  }

  @Test
  void aDeletionReachesTheParticipantsTheEventListsEvenThoughTheMissionIsGone() {
    creationService.createFromEvent(
        MissionNotices.deleted(mission.getId(), mission.getName(), Set.of(ALICE, BOB), ACTOR));

    assertThat(inbox(ALICE)).containsExactly(NotificationType.MISSION_DELETED);
    assertThat(inbox(BOB)).containsExactly(NotificationType.MISSION_DELETED);
  }

  @Test
  void startingAMissionAsksOnlyThoseWhoHaveNotCheckedInAndACheckInClearsOneNotice() {
    MissionParticipant alice =
        mission.getParticipants().stream()
            .filter(p -> ALICE.equals(p.getUser().getId()))
            .findFirst()
            .orElseThrow();
    alice.setStartTime(Instant.now());
    participantRepository.saveAndFlush(alice);

    creationService.createFromEvent(
        MissionNotices.started(mission.getId(), mission.getName(), Instant.now(), ACTOR));

    assertThat(inbox(ALICE)).isEmpty();
    assertThat(inbox(BOB)).containsExactly(NotificationType.MISSION_CHECKIN_OPEN);

    creationService.createFromEvent(MissionNotices.checkedIn(mission.getId(), BOB));

    assertThat(inbox(BOB)).isEmpty();
  }

  @Test
  void aReminderIsRaisedOncePerMissionAndAsksEachRegisteredParticipant() {
    int first = reminderProducer.produce(Instant.now(), 100);
    int second = reminderProducer.produce(Instant.now(), 100);

    assertThat(first).isEqualTo(2);
    assertThat(second).isZero();
    assertThat(missionRepository.findById(mission.getId()).orElseThrow().getReminder24hSentAt())
        .isNotNull();
  }

  @Test
  void aMissionBeyondTheWindowOrAlreadyStartedGetsNoReminder() {
    mission.setMeetingTime(Instant.now().plus(3, ChronoUnit.DAYS));
    missionRepository.saveAndFlush(mission);
    assertThat(reminderProducer.produce(Instant.now(), 100)).isZero();

    mission.setMeetingTime(Instant.now().minus(1, ChronoUnit.HOURS));
    missionRepository.saveAndFlush(mission);
    assertThat(reminderProducer.produce(Instant.now(), 100)).isZero();

    mission.setMeetingTime(Instant.now().plus(40, ChronoUnit.MINUTES));
    mission.setStatus("CANCELLED");
    missionRepository.saveAndFlush(mission);
    assertThat(reminderProducer.produce(Instant.now(), 100)).isZero();
  }

  @Test
  void theOneHourReminderIsRaisedInItsOwnWindow() {
    mission.setMeetingTime(Instant.now().plus(40, ChronoUnit.MINUTES));
    missionRepository.saveAndFlush(mission);

    assertThat(reminderProducer.produce(Instant.now(), 100)).isEqualTo(2);
    assertThat(reminderProducer.produce(Instant.now(), 100)).isZero();
    assertThat(missionRepository.findById(mission.getId()).orElseThrow().getReminder1hSentAt())
        .isNotNull();
  }

  @Test
  void aMissionPastItsPlannedEndWithoutAnEndTimeIsReportedOnce() {
    mission.setStatus("ACTIVE");
    mission.setPlannedEndTime(Instant.now().minus(7, ChronoUnit.HOURS));
    missionRepository.saveAndFlush(mission);

    assertThat(neverEndedProducer.produce(Instant.now(), 100)).isEqualTo(1);
    assertThat(neverEndedProducer.produce(Instant.now(), 100)).isZero();
  }

  @Test
  void aMissionWhosePlannedEndLiesBeyondTheWindowIsHistoryAndNeverReported() {
    mission.setStatus("COMPLETED");
    mission.setPlannedEndTime(Instant.now().minus(20, ChronoUnit.DAYS));
    missionRepository.saveAndFlush(mission);
    assertThat(neverEndedProducer.produce(Instant.now(), 100)).isZero();

    mission.setPlannedEndTime(Instant.now().minus(10, ChronoUnit.DAYS));
    missionRepository.saveAndFlush(mission);
    assertThat(neverEndedProducer.produce(Instant.now(), 100)).isEqualTo(1);
  }

  @Test
  void aBacklogOfAThousandMissionsIsReportedOverSuccessiveTicksAndNeverTwice() {
    Squadron iridium = squadronRepository.findById(Squadron.IRIDIUM_ID).orElseThrow();
    List<Mission> backlog = new ArrayList<>();
    for (int i = 0; i < 1_000; i++) {
      Mission overdue = new Mission();
      overdue.setOwningOrgUnit(iridium);
      overdue.setName("Backlog " + i);
      overdue.setStatus("ACTIVE");
      overdue.setOwner(mission.getOwner());
      overdue.setPlannedEndTime(Instant.now().minus(7, ChronoUnit.HOURS).minusSeconds(i));
      backlog.add(overdue);
    }
    missionRepository.saveAllAndFlush(backlog);

    int ticks = 0;
    int raised;
    do {
      raised = neverEndedProducer.produce(Instant.now(), 100);
      assertThat(raised).isLessThanOrEqualTo(100);
      ticks += raised > 0 ? 1 : 0;
    } while (raised > 0);

    Set<UUID> reported = new HashSet<>();
    long reports = 0;
    for (NoticeEvent event :
        events.stream(NoticeEvent.class)
            .filter(e -> e.eventType() == NotificationEventType.MISSION_NEVER_ENDED)
            .toList()) {
      reported.add(event.entityId());
      reports++;
    }
    assertThat(ticks).isEqualTo(10);
    assertThat(reports).isEqualTo(1_000);
    assertThat(reported).hasSize(1_000);
    assertThat(neverEndedProducer.produce(Instant.now(), 100)).isZero();
  }

  @Test
  void aMissionThatEndedOrIsOnlySlightlyLateIsNotReported() {
    mission.setStatus("ACTIVE");
    mission.setPlannedEndTime(Instant.now().minus(1, ChronoUnit.HOURS));
    missionRepository.saveAndFlush(mission);
    assertThat(neverEndedProducer.produce(Instant.now(), 100)).isZero();

    mission.setPlannedEndTime(Instant.now().minus(9, ChronoUnit.HOURS));
    mission.setActualEndTime(Instant.now().minus(8, ChronoUnit.HOURS));
    missionRepository.saveAndFlush(mission);
    assertThat(neverEndedProducer.produce(Instant.now(), 100)).isZero();
  }

  @Test
  void theNeverEndedNoticeGoesToTheOwnerAndThePlainParticipantsAreLeftAlone() {
    creationService.createFromEvent(
        MissionNotices.neverEnded(mission.getId(), mission.getName(), Instant.now()));

    assertThat(inbox(OWNER)).containsExactly(NotificationType.MISSION_NEVER_ENDED);
    assertThat(inbox(ALICE)).isEmpty();
  }
}
