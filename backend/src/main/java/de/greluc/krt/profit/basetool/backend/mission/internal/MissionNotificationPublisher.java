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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.JobType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipKind;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionEndObserver;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionStatusObserver;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionWithdrawalObserver;
import de.greluc.krt.profit.basetool.backend.mission.api.events.MissionNotices;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.notification.api.events.OrgUnitRef;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/**
 * Publishes the notifications of the mission services (REQ-MISSION-021…029). Every method is called
 * inside the transaction that changes the mission and publishes after the commit, never for a
 * change that rolls back.
 */
@Service
@RequiredArgsConstructor
public class MissionNotificationPublisher {

  /** How close to the start a participant leaving still counts as dropping out. */
  private static final Duration LATE_LEAVE_WINDOW = Duration.ofHours(24);

  private final ApplicationEventPublisher eventPublisher;
  private final UserService userService;
  private final MissionRecipientDirectoryImpl missionRecipients;
  private final ShipRepository shipRepository;
  private final MissionWithdrawalObserver missionWithdrawalObserver;
  private final MissionStatusObserver missionStatusObserver;
  private final MissionEndObserver missionEndObserver;

  private void publish(@NotNull Mission mission, @NotNull NoticeEvent notice) {
    eventPublisher.publishEvent(notice.inOrgUnit(subjectUnit(mission)));
  }

  static @Nullable OrgUnitRef subjectUnit(@NotNull Mission mission) {
    OrgUnit owner = mission.getOwningOrgUnit();
    return owner == null ? null : new OrgUnitRef(owner.getId(), owner.getKind());
  }

  /**
   * Announces a moved meeting time or planned start and resets the reminders for the new time.
   *
   * @param mission the managed mission, already carrying the new times
   * @param oldMeetingTime the meeting time before the change
   * @param oldPlannedStart the planned start before the change
   */
  public void scheduleChanged(
      @NotNull Mission mission,
      @Nullable Instant oldMeetingTime,
      @Nullable Instant oldPlannedStart) {
    boolean meetingMoved = !Objects.equals(oldMeetingTime, mission.getMeetingTime());
    boolean startMoved = !Objects.equals(oldPlannedStart, mission.getPlannedStartTime());
    if (!meetingMoved && !startMoved) {
      return;
    }
    mission.setReminder24hSentAt(null);
    mission.setReminder1hSentAt(null);
    Instant before = meetingMoved ? oldMeetingTime : oldPlannedStart;
    Instant after = meetingMoved ? mission.getMeetingTime() : mission.getPlannedStartTime();
    publish(
        mission,
        MissionNotices.rescheduled(
            mission.getId(), mission.getName(), before, after, userService.currentActor()));
  }

  /**
   * Announces what a status change means: cancelled, started (check-in open) or completed without
   * an end time. Lets the module that keeps the mission's routes know when the mission is over or
   * opened again.
   *
   * @param mission the managed mission, already carrying the new status
   * @param oldStatus the status before the change
   */
  public void statusChanged(@NotNull Mission mission, @Nullable String oldStatus) {
    String status = mission.getStatus();
    if (status == null || status.equals(oldStatus)) {
      return;
    }
    if (UnitShipRelease.isFinished(status) != UnitShipRelease.isFinished(oldStatus)) {
      missionStatusObserver.finishedChanged(mission.getId());
    }
    ActorRef actor = userService.currentActor();
    switch (status) {
      case "CANCELLED" -> {
        withdrawing(mission);
        publish(mission, MissionNotices.cancelled(mission.getId(), mission.getName(), actor));
      }
      case "ACTIVE" ->
          publish(
              mission,
              MissionNotices.started(
                  mission.getId(), mission.getName(), mission.getActualStartTime(), actor));
      case "COMPLETED" -> {
        missionEndObserver.missionEnded(mission.getId());
        if (mission.getActualEndTime() == null) {
          markNeverEnded(mission);
        }
      }
      default -> {}
    }
  }

  /**
   * Announces that the stored plan of a mission route changed.
   *
   * @param mission the mission
   * @param routeId the route
   * @param position the route's place in the mission's order, counted from 1
   * @param recipients the registered participants of the fleet's units
   */
  public void routePlanChanged(
      @NotNull Mission mission,
      @NotNull UUID routeId,
      int position,
      @NotNull Set<UUID> recipients) {
    publish(
        mission,
        MissionNotices.routePlanChanged(
            mission.getId(),
            mission.getName(),
            routeId,
            position,
            recipients,
            userService.currentActor()));
  }

  /**
   * Lets the modules that keep parts of the mission end what still runs and take their notices
   * back. Called while the mission's rows are still there.
   *
   * @param mission the managed mission that is cancelled or about to be deleted
   */
  public void withdrawing(@NotNull Mission mission) {
    missionEndObserver.missionEnded(mission.getId());
    missionWithdrawalObserver.missionWithdrawn(mission.getId());
  }

  /**
   * Announces that a mission got its end time, and re-arms the never-ended notice when the planned
   * end moved.
   *
   * @param mission the managed mission, already carrying the new times
   * @param oldPlannedEnd the planned end before the change
   * @param oldActualEnd the actual end before the change
   */
  public void endChanged(
      @NotNull Mission mission, @Nullable Instant oldPlannedEnd, @Nullable Instant oldActualEnd) {
    if (!Objects.equals(oldPlannedEnd, mission.getPlannedEndTime())) {
      mission.setNeverEndedNotifiedAt(null);
    }
    if (oldActualEnd == null && mission.getActualEndTime() != null) {
      mission.setNeverEndedNotifiedAt(null);
      eventPublisher.publishEvent(MissionNotices.endRecorded(mission.getId()));
    }
  }

  /**
   * Tells the leadership that a mission is over but has no end time, once.
   *
   * @param mission the managed mission
   */
  public void markNeverEnded(@NotNull Mission mission) {
    if (mission.getNeverEndedNotifiedAt() != null) {
      return;
    }
    mission.setNeverEndedNotifiedAt(Instant.now());
    publish(
        mission,
        MissionNotices.neverEnded(mission.getId(), mission.getName(), mission.getPlannedEndTime()));
  }

  /**
   * Announces a deleted mission to the participants captured before the delete.
   *
   * @param mission the deleted mission
   * @param participantUserIds the registered participants captured before the delete
   */
  public void deleted(@NotNull Mission mission, @NotNull Set<UUID> participantUserIds) {
    publish(
        mission,
        MissionNotices.deleted(
            mission.getId(), mission.getName(), participantUserIds, userService.currentActor()));
  }

  /**
   * Announces that somebody else added a member to a mission.
   *
   * @param mission the managed mission
   * @param participant the added participant
   */
  public void participantAdded(@NotNull Mission mission, @NotNull MissionParticipant participant) {
    User user = participant.getUser();
    ActorRef actor = userService.currentActor();
    if (user == null || user.getId().equals(actor.id()) || !mayNotifyParticipant(mission, user)) {
      return;
    }
    publish(
        mission,
        MissionNotices.participantAdded(
            mission.getId(),
            mission.getName(),
            user.getId(),
            mission.referenceTime(),
            participant.getPayoutPreference().name(),
            actor));
  }

  /**
   * Announces a removed participant: to the member when somebody else removed them, to the
   * leadership when they left themselves with a slot, a role or a close start.
   *
   * @param mission the managed mission
   * @param participant the participant being removed, before the removal
   */
  public void participantRemoved(
      @NotNull Mission mission, @NotNull MissionParticipant participant) {
    User user = participant.getUser();
    if (user == null) {
      return;
    }
    ActorRef actor = userService.currentActor();
    if (!user.getId().equals(actor.id())) {
      publish(
          mission,
          MissionNotices.participantRemoved(
              mission.getId(),
              mission.getName(),
              user.getId(),
              actor,
              mayNotifyParticipant(mission, user)));
      return;
    }
    List<String> freed = freedSlots(mission, participant);
    Instant start = mission.referenceTime();
    boolean closeStart =
        start != null
            && start.isAfter(Instant.now())
            && Duration.between(Instant.now(), start).compareTo(LATE_LEAVE_WINDOW) < 0;
    if (freed.isEmpty() && !closeStart) {
      return;
    }
    publish(
        mission,
        MissionNotices.participantLeft(
            mission.getId(),
            mission.getName(),
            user.getId(),
            actor.name(),
            freed.isEmpty() ? null : String.join(", ", freed)));
  }

  /**
   * Announces that a participant checked in, clearing their open check-in notice.
   *
   * @param mission the managed mission
   * @param participant the participant who checked in
   */
  public void checkedIn(@NotNull Mission mission, @NotNull MissionParticipant participant) {
    if (participant.getUser() != null) {
      eventPublisher.publishEvent(
          MissionNotices.checkedIn(mission.getId(), participant.getUser().getId()));
    }
  }

  /**
   * Tells a member that they became responsible for part of a mission; nothing happens when they
   * made the change themselves.
   *
   * @param mission the managed mission
   * @param recipientId the new responsible member
   * @param roleCode {@code OWNER}, {@code MANAGER}, {@code PARTY_LEAD} or {@code UNIT_RESPONSIBLE}
   */
  public void responsibilityAssigned(
      @NotNull Mission mission, @NotNull UUID recipientId, @NotNull String roleCode) {
    ActorRef actor = userService.currentActor();
    if (recipientId.equals(actor.id())) {
      return;
    }
    publish(
        mission,
        MissionNotices.responsibilityAssigned(
            mission.getId(), mission.getName(), recipientId, roleCode, actor));
  }

  /**
   * Tells the owner of a ship or loaner that it was assigned to a mission unit (REQ-HANGAR-005), in
   * the loaner wording for a loaner; nothing happens when the owner assigned it. The notice names
   * the ship's type as the database holds it, never a ship type the persistence context loaded
   * before.
   *
   * @param mission the managed mission
   * @param unit the managed unit
   * @param ship the assigned ship or loaner
   */
  public void shipAssigned(
      @NotNull Mission mission, @NotNull MissionUnit unit, @NotNull Ship ship) {
    ActorRef actor = userService.currentActor();
    UUID ownerId = ship.getOwner().getId();
    if (ownerId.equals(actor.id())) {
      return;
    }
    publish(
        mission,
        MissionNotices.shipAssigned(
            unit.getId(),
            ownerId,
            shipRepository.findShipTypeName(ship.getId()).orElse(null),
            ShipKind.of(ship),
            mission.getName(),
            unit.getName(),
            mission.getPlannedStartTime(),
            actor));
  }

  /**
   * Clears the owner's assignment notice when their ship was taken off a unit (REQ-HANGAR-005).
   *
   * @param unitId the unit
   * @param ship the ship that was taken off
   */
  public void shipUnassigned(@NotNull UUID unitId, @NotNull Ship ship) {
    eventPublisher.publishEvent(MissionNotices.shipUnassigned(unitId, ship.getOwner().getId()));
  }

  /**
   * The registered participants of a mission, for a delete that takes the rows with it.
   *
   * @param mission the managed mission
   * @return the participants' user ids; never {@code null}
   */
  @NotNull
  public static Set<UUID> participantUserIds(@NotNull Mission mission) {
    Set<UUID> ids = new HashSet<>();
    for (MissionParticipant participant : mission.getParticipants()) {
      if (participant.getUser() != null) {
        ids.add(participant.getUser().getId());
      }
    }
    return ids;
  }

  /**
   * Captures the readable audience before deleting a mission and its participants.
   *
   * @param mission the mission to delete
   * @return the current recipients of its deletion notice
   */
  @NotNull
  Set<UUID> visibleParticipantUserIds(@NotNull Mission mission) {
    return missionRecipients.visibleMembers(mission, participantUserIds(mission));
  }

  private boolean mayNotifyParticipant(Mission mission, User user) {
    return !missionRecipients.visibleMembers(mission, Set.of(user.getId())).isEmpty();
  }

  private static List<String> freedSlots(Mission mission, MissionParticipant participant) {
    List<String> freed = new ArrayList<>();
    JobType planned = participant.getPlannedMissionJobType();
    if (planned != null && planned.getName() != null) {
      freed.add(planned.getName());
    }
    for (MissionUnit unit : mission.getAssignedUnits()) {
      boolean crewed =
          unit.getCrew().stream()
              .anyMatch(crew ->
                  crew.getParticipant() != null
                      && crew.getParticipant().getId().equals(participant.getId()));
      if (crewed && unit.getName() != null) {
        freed.add(unit.getName());
      }
    }
    return freed;
  }
}
