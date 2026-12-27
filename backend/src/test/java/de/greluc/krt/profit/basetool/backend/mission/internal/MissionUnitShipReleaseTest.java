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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.MissionAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.AccountMerge;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeaveCause;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Pins that a ship leaving its missions leaves the mission units its cause releases, that each unit
 * records its change and refreshes its mission's crew board, and that the gap notice carries the
 * cause, for a single ship, for a ship of an account merge's source and for the account deletion's
 * set-based release.
 */
@ExtendWith(MockitoExtension.class)
class MissionUnitShipReleaseTest {

  @Mock private MissionUnitRepository missionUnitRepository;
  @Mock private AuditRecorder auditRecorder;
  @Mock private ApplicationEventPublisher eventPublisher;
  @Mock private UserService userService;
  @Mock private LiveSyncPublisher liveSync;

  @Mock private MissionChosenLoadouts chosenLoadouts;

  @InjectMocks private MissionUnitShipRelease release;

  @Test
  void releasesTheShipFromEveryUnitAndRecordsEachUnit() {
    UUID shipId = UUID.randomUUID();
    Ship ship = new Ship();
    ship.setId(shipId);
    Mission mission = new Mission();
    mission.setId(UUID.randomUUID());
    mission.setName("Op Aurora");
    MissionUnit unit = new MissionUnit();
    unit.setId(UUID.randomUUID());
    unit.setShip(ship);
    unit.setMission(mission);
    when(missionUnitRepository.findByShipIdInOrderById(List.of(shipId))).thenReturn(List.of(unit));
    when(userService.currentActor()).thenReturn(ACTOR);

    assertThat(release.shipsLeave(List.of(shipId), ShipLeaveCause.DELETED)).isEqualTo(1);

    assertThat(unit.getShip()).isNull();
    verify(missionUnitRepository).save(unit);
    verify(auditRecorder)
        .record(
            eq(MissionAuditEventType.MISSION_UNIT_UPDATED),
            eq(mission.getId()),
            eq("Op Aurora"),
            isNull(),
            any());
  }

  @Test
  void locksTheUnitsOfAllShipsBeforeItWritesTheFirst_andReportsEachWithItsOwnShip() {
    Ship first = new Ship();
    first.setId(UUID.randomUUID());
    Ship last = new Ship();
    last.setId(UUID.randomUUID());
    MissionUnit alpha = unitOf(last, "Alpha", "PLANNED");
    MissionUnit bravo = unitOf(first, "Bravo", "PLANNED");
    List<UUID> ships = List.of(first.getId(), last.getId());
    when(missionUnitRepository.findByShipIdInOrderById(ships)).thenReturn(List.of(alpha, bravo));
    when(userService.currentActor()).thenReturn(ACTOR);

    assertThat(release.shipsLeave(ships, ShipLeaveCause.DELETED)).isEqualTo(2);

    InOrder order = inOrder(missionUnitRepository, auditRecorder);
    order.verify(missionUnitRepository).lockIdsCarrying(ships);
    order.verify(missionUnitRepository).findByShipIdInOrderById(ships);
    order.verify(missionUnitRepository).save(alpha);
    order
        .verify(auditRecorder)
        .record(any(), any(), any(), any(), detail("shipDetached=" + last.getId()));
    order.verify(missionUnitRepository).save(bravo);
    order
        .verify(auditRecorder)
        .record(any(), any(), any(), any(), detail("shipDetached=" + first.getId()));
  }

  @Test
  void noShips_lockAndReleaseNothing() {
    release.lockUnitsOf(List.of());

    assertThat(release.shipsLeave(List.of(), ShipLeaveCause.DELETED)).isZero();

    verifyNoInteractions(missionUnitRepository);
  }

  private static CharSequence detail(String part) {
    return argThat(details -> details != null && details.toString().contains(part));
  }

  @Test
  void aShipWithoutUnitsReleasesNothing() {
    UUID shipId = UUID.randomUUID();
    when(missionUnitRepository.findByShipIdInOrderById(List.of(shipId))).thenReturn(List.of());

    assertThat(release.shipsLeave(List.of(shipId), ShipLeaveCause.DELETED)).isZero();

    verifyNoInteractions(auditRecorder);
  }

  private static final ActorRef ACTOR = new ActorRef(UUID.randomUUID(), "Ada");

  private MissionUnit assignedUnit(UUID shipId, String missionStatus) {
    ShipType type = new ShipType();
    type.setName("Cutlass Black");
    Ship ship = new Ship();
    ship.setId(shipId);
    ship.setShipType(type);
    ship.setName("Private free-text name");
    Mission mission = new Mission();
    mission.setId(UUID.randomUUID());
    mission.setName("Op Aurora");
    mission.setStatus(missionStatus);
    MissionUnit unit = new MissionUnit();
    unit.setId(UUID.randomUUID());
    unit.setName("Alpha");
    unit.setShip(ship);
    unit.setMission(mission);
    when(missionUnitRepository.findByShipIdInOrderById(List.of(shipId))).thenReturn(List.of(unit));
    return unit;
  }

  @Test
  void deletingAShipOfAnUnfinishedMissionTellsTheLeadershipAndTheUnitsResponsible() {
    UUID shipId = UUID.randomUUID();
    MissionUnit unit = assignedUnit(shipId, "ACTIVE");
    User responsible = new User();
    responsible.setId(UUID.randomUUID());
    unit.setResponsibleUser(responsible);
    when(userService.currentActor()).thenReturn(ACTOR);

    release.shipsLeave(List.of(shipId), ShipLeaveCause.DELETED);

    ArgumentCaptor<Object> captured = ArgumentCaptor.forClass(Object.class);
    verify(eventPublisher).publishEvent(captured.capture());
    NoticeEvent notice = (NoticeEvent) captured.getValue();
    assertThat(notice.eventType()).isEqualTo(NotificationEventType.HANGAR_SHIP_LEFT_MISSION);
    assertThat(notice.contextMissionId()).isEqualTo(unit.getMission().getId());
    assertThat(notice.contextRecipientUserId()).isEqualTo(responsible.getId());
    assertThat(notice.actorSub()).isEqualTo(ACTOR.id());
    assertThat(notice.renderParams())
        .containsEntry("shipType", "Cutlass Black")
        .containsEntry("unit", "Alpha")
        .containsEntry("mission", "Op Aurora")
        .containsEntry("causeCode", "DELETED")
        .doesNotContainValue("Private free-text name");
  }

  @Test
  void aShipLeavingInAnAccountMergeAddressesTheSourcesUnitToTheTarget_andAnotherMembersToThem() {
    UUID shipId = UUID.randomUUID();
    Ship ship = new Ship();
    ship.setId(shipId);
    MissionUnit sourcesUnit = unitOf(ship, "Alpha", "PLANNED");
    MissionUnit othersUnit = unitOf(ship, "Bravo", "ACTIVE");
    when(missionUnitRepository.findByShipIdInOrderById(List.of(shipId)))
        .thenReturn(List.of(sourcesUnit, othersUnit));
    User source = userWithId();
    User other = userWithId();
    sourcesUnit.setResponsibleUser(source);
    othersUnit.setResponsibleUser(other);
    UUID target = UUID.randomUUID();
    when(userService.currentActor()).thenReturn(ACTOR);

    assertThat(
            release.shipsLeave(
                List.of(shipId),
                ShipLeaveCause.LOANER_ENDED,
                new AccountMerge(source.getId(), target)))
        .isEqualTo(2);

    ArgumentCaptor<Object> captured = ArgumentCaptor.forClass(Object.class);
    verify(eventPublisher, times(2)).publishEvent(captured.capture());
    assertThat(captured.getAllValues())
        .extracting(notice -> ((NoticeEvent) notice).contextRecipientUserId())
        .containsExactly(target, other.getId());
  }

  private static User userWithId() {
    User user = new User();
    user.setId(UUID.randomUUID());
    return user;
  }

  @Test
  void deletingAShipOfAFinishedMissionAnnouncesNothing() {
    UUID shipId = UUID.randomUUID();
    assignedUnit(shipId, "COMPLETED");
    when(userService.currentActor()).thenReturn(ACTOR);

    release.shipsLeave(List.of(shipId), ShipLeaveCause.DELETED);

    verify(eventPublisher, never()).publishEvent(any(Object.class));
  }

  @Test
  void deletingAShipThatIsInNoUnitAnnouncesNothing() {
    UUID shipId = UUID.randomUUID();
    when(missionUnitRepository.findByShipIdInOrderById(List.of(shipId))).thenReturn(List.of());

    release.shipsLeave(List.of(shipId), ShipLeaveCause.DELETED);

    verify(eventPublisher, never()).publishEvent(any(Object.class));
    verifyNoInteractions(userService);
  }

  private static MissionUnit unitOf(Ship ship, String name, String missionStatus) {
    Mission mission = new Mission();
    mission.setId(UUID.randomUUID());
    mission.setName("Op " + name);
    mission.setStatus(missionStatus);
    MissionUnit unit = new MissionUnit();
    unit.setId(UUID.randomUUID());
    unit.setName(name);
    unit.setShip(ship);
    unit.setMission(mission);
    return unit;
  }

  @Test
  void aShipThatIsNoLongerFlightReadyLeavesOnlyTheUnfinishedMissions() {
    UUID shipId = UUID.randomUUID();
    ShipType type = new ShipType();
    type.setName("Javelin");
    Ship ship = new Ship();
    ship.setId(shipId);
    ship.setShipType(type);
    MissionUnit planned = unitOf(ship, "Alpha", "PLANNED");
    MissionUnit completed = unitOf(ship, "Bravo", "COMPLETED");
    MissionUnit cancelled = unitOf(ship, "Charlie", "CANCELLED");
    when(missionUnitRepository.findByShipIdInOrderById(List.of(shipId)))
        .thenReturn(List.of(planned, completed, cancelled));
    when(userService.currentActor()).thenReturn(ACTOR);

    assertThat(release.shipsLeave(List.of(shipId), ShipLeaveCause.NOT_FLIGHT_READY)).isEqualTo(1);

    assertThat(planned.getShip()).isNull();
    assertThat(completed.getShip()).as("a completed mission keeps the ship").isSameAs(ship);
    assertThat(cancelled.getShip()).as("a cancelled mission keeps the ship").isSameAs(ship);
    verify(missionUnitRepository, never()).save(completed);
    ArgumentCaptor<Object> captured = ArgumentCaptor.forClass(Object.class);
    verify(eventPublisher).publishEvent(captured.capture());
    NoticeEvent notice = (NoticeEvent) captured.getValue();
    assertThat(notice.contextMissionId()).isEqualTo(planned.getMission().getId());
    assertThat(notice.renderParams())
        .containsEntry("causeCode", "NOT_FLIGHT_READY")
        .containsEntry("shipType", "Javelin");
  }

  @Test
  void aShipOfFinishedMissionsOnlyThatStaysHeldReleasesNothing() {
    UUID shipId = UUID.randomUUID();
    assignedUnit(shipId, "COMPLETED");

    assertThat(release.shipsLeave(List.of(shipId), ShipLeaveCause.NOT_FLIGHT_READY)).isZero();

    verifyNoInteractions(auditRecorder, eventPublisher, userService, liveSync);
  }

  @Test
  void eachReleasedUnitRefreshesItsMissionsCrewBoard() {
    UUID shipId = UUID.randomUUID();
    MissionUnit unit = assignedUnit(shipId, "COMPLETED");
    when(userService.currentActor()).thenReturn(ACTOR);

    release.shipsLeave(List.of(shipId), ShipLeaveCause.DELETED);

    verify(liveSync)
        .publishAfterCommit(
            LiveSyncTopic.of(LiveSyncTopicClass.MISSION, unit.getMission().getId()),
            List.of("crew"));
  }

  private static UnitShipRelease erasedRelease(String missionStatus, UUID responsibleId) {
    return new UnitShipRelease(
        UUID.randomUUID(),
        "Alpha",
        UUID.randomUUID(),
        "Op Aurora",
        missionStatus,
        responsibleId,
        UUID.randomUUID(),
        "Cutlass Black");
  }

  @Test
  void anAccountDeletionReleasesTheUnitsInBulkAndRecordsEachUnit() {
    UUID ownerId = UUID.randomUUID();
    UnitShipRelease open = erasedRelease("PLANNED", null);
    UnitShipRelease finished = erasedRelease("COMPLETED", null);
    when(missionUnitRepository.findShipReleasesByShipOwnerId(ownerId))
        .thenReturn(List.of(open, finished));
    when(userService.currentActor()).thenReturn(ACTOR);

    assertThat(release.beforeOwnerShipsDelete(ownerId)).isEqualTo(2);

    InOrder order = inOrder(missionUnitRepository);
    order.verify(missionUnitRepository).findShipReleasesByShipOwnerId(ownerId);
    order.verify(missionUnitRepository).releaseShipsOfOwner(eq(ownerId), any());
    verify(missionUnitRepository, never()).findByShipIdInOrderById(any());
    verify(missionUnitRepository, never()).save(any());
    for (UnitShipRelease each : List.of(open, finished)) {
      String details = "unit=" + each.unitId() + " shipDetached=" + each.shipId();
      verify(auditRecorder)
          .record(
              eq(MissionAuditEventType.MISSION_UNIT_UPDATED),
              eq(each.missionId()),
              eq("Op Aurora"),
              isNull(),
              argThat(text -> text != null && details.contentEquals(text)));
    }
  }

  @Test
  void anAccountDeletionAnnouncesOnlyTheUnfinishedMissionsGap() {
    UUID ownerId = UUID.randomUUID();
    UUID responsible = UUID.randomUUID();
    UnitShipRelease open = erasedRelease("ACTIVE", responsible);
    when(missionUnitRepository.findShipReleasesByShipOwnerId(ownerId))
        .thenReturn(List.of(open, erasedRelease("CANCELLED", responsible)));
    when(userService.currentActor()).thenReturn(ACTOR);

    release.beforeOwnerShipsDelete(ownerId);

    ArgumentCaptor<Object> captured = ArgumentCaptor.forClass(Object.class);
    verify(eventPublisher).publishEvent(captured.capture());
    NoticeEvent notice = (NoticeEvent) captured.getValue();
    assertThat(notice.eventType()).isEqualTo(NotificationEventType.HANGAR_SHIP_LEFT_MISSION);
    assertThat(notice.contextMissionId()).isEqualTo(open.missionId());
    assertThat(notice.contextRecipientUserId()).isEqualTo(responsible);
    assertThat(notice.actorSub()).isEqualTo(ACTOR.id());
    assertThat(notice.renderParams())
        .containsEntry("shipType", "Cutlass Black")
        .containsEntry("unit", "Alpha")
        .containsEntry("mission", "Op Aurora")
        .containsEntry("causeCode", "DELETED");
  }

  @Test
  void anAccountDeletionNeverNamesTheDepartingMemberAsTheNoticesRecipient() {
    UUID ownerId = UUID.randomUUID();
    when(missionUnitRepository.findShipReleasesByShipOwnerId(ownerId))
        .thenReturn(List.of(erasedRelease("PLANNED", ownerId)));
    when(userService.currentActor()).thenReturn(ActorRef.system());

    release.beforeOwnerShipsDelete(ownerId);

    ArgumentCaptor<Object> captured = ArgumentCaptor.forClass(Object.class);
    verify(eventPublisher).publishEvent(captured.capture());
    NoticeEvent notice = (NoticeEvent) captured.getValue();
    assertThat(notice.contextRecipientUserId()).isNull();
    assertThat(notice.actorSub()).isNull();
  }

  @Test
  void anAccountDeletionOfAMemberWhoseShipsAreInNoUnitTouchesNothing() {
    UUID ownerId = UUID.randomUUID();
    when(missionUnitRepository.findShipReleasesByShipOwnerId(ownerId)).thenReturn(List.of());

    assertThat(release.beforeOwnerShipsDelete(ownerId)).isZero();

    verify(missionUnitRepository, never()).releaseShipsOfOwner(any(), any());
    verifyNoInteractions(auditRecorder, eventPublisher, userService);
  }
}
