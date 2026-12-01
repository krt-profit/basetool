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

import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.squadron;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.MissionAuditEventType;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OrgUnitKind;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipantRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionVisibility;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.scope.api.OrgUnitStampingService;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;

/**
 * Unit tests for the section-patch methods of {@link MissionService}.
 *
 * <ul>
 *   <li>A patch updates only the fields of its section.
 *   <li>A mismatching {@code expectedVersion} throws {@link
 *       ObjectOptimisticLockingFailureException}.
 *   <li>The schedule validation (meeting &le; plannedStart &le; plannedEnd) still applies.
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class MissionServiceSectionPatchTest {

  @Mock private MissionRepository missionRepository;

  @Mock private MissionParticipantRepository missionParticipantRepository;

  @Mock private MissionOwnershipRepository missionOwnershipRepository;

  @Mock private UserRepository userRepository;

  @Mock private RequestScopeResolver requestScopeResolver;
  @Mock private OrgUnitStampingService orgUnitStampingService;

  @Mock private AuditService auditService;

  private MissionService missionService;

  private UUID missionId;
  private Mission existing;

  @BeforeEach
  void setUp() {
    missionService =
        new MissionService(
            missionRepository,
            missionParticipantRepository,
            userRepository,
            null,
            null,
            missionOwnershipRepository,
            null,
            null,
            null,
            requestScopeResolver,
            orgUnitStampingService,
            null,
            auditService,
            null,
            mock(MissionNotificationPublisher.class),
            mock(MissionVisibility.class),
            null,
            null,
            null);
    missionId = UUID.randomUUID();
    existing = new Mission();
    existing.setId(missionId);
    existing.setVersion(7L);
    existing.setCoreVersion(4L);
    existing.setScheduleVersion(5L);
    existing.setFlagsVersion(6L);
    existing.setName("Old name");
    existing.setDescription("Old desc");
    existing.setStatus("PLANNED");
    existing.setIsInternal(false);
    existing.setPlannedStartTime(Instant.parse("2030-01-01T10:00:00Z"));
    existing.setPlannedEndTime(Instant.parse("2030-01-01T12:00:00Z"));

    lenient()
        .when(missionRepository.bumpCoreVersionIfMatches(eq(missionId), anyLong()))
        .thenReturn(1);
    lenient()
        .when(missionRepository.bumpScheduleVersionIfMatches(eq(missionId), anyLong()))
        .thenReturn(1);
    lenient()
        .when(missionRepository.bumpFlagsVersionIfMatches(eq(missionId), anyLong()))
        .thenReturn(1);
    lenient()
        .when(missionRepository.bumpPartyLeadVersionIfMatches(eq(missionId), anyLong()))
        .thenReturn(1);
    lenient()
        .when(missionRepository.bumpOwningOrgUnitVersionIfMatches(eq(missionId), anyLong()))
        .thenReturn(1);
  }

  @Test
  void updateCoreSection_shouldUpdateOnlyCoreFields_whenCoreVersionMatches() {
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    when(missionRepository.save(any(Mission.class))).thenAnswer(inv -> inv.getArgument(0));

    Mission result =
        missionService.updateCoreSection(
            missionId,
            "New name",
            "New desc",
            "https://example.org/cal",
            "PLANNED",
            null,
            null,
            4L);

    assertEquals("New name", result.getName());
    assertEquals("New desc", result.getDescription());
    assertEquals("https://example.org/cal", result.getCalendarLink());
    assertEquals("PLANNED", result.getStatus());
    assertEquals(5L, result.getCoreVersion());
    assertEquals(5L, result.getScheduleVersion());
    assertEquals(6L, result.getFlagsVersion());
    assertEquals(Instant.parse("2030-01-01T10:00:00Z"), result.getPlannedStartTime());
    assertFalse(result.getIsInternal());
  }

  @Test
  void updateCoreSection_shouldThrow409_whenCoreVersionMismatch() {
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));

    when(missionRepository.bumpCoreVersionIfMatches(missionId, 3L)).thenReturn(0);
    assertThrows(
        ObjectOptimisticLockingFailureException.class,
        () -> missionService.updateCoreSection(missionId, "X", null, null, null, null, null, 3L));
  }

  @Test
  void updateCoreSection_shouldAlsoBumpScheduleAndStampActualStart_whenStatusTransitionsToActive() {
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    when(missionRepository.save(any(Mission.class))).thenAnswer(inv -> inv.getArgument(0));

    Instant before = Instant.now();

    Mission result =
        missionService.updateCoreSection(
            missionId, "Old name", "Old desc", null, "ACTIVE", null, null, 4L);

    Instant after = Instant.now();

    assertNotNull(result.getActualStartTime());
    assertTrue(!result.getActualStartTime().isBefore(before));
    assertTrue(!result.getActualStartTime().isAfter(after));
    assertEquals("ACTIVE", result.getStatus());
    assertEquals(5L, result.getCoreVersion());
    assertEquals(6L, result.getScheduleVersion());
    assertEquals(6L, result.getFlagsVersion());
  }

  @Test
  void updateScheduleSection_shouldUpdateOnlyScheduleFields_whenScheduleVersionMatches() {
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    when(missionRepository.save(any(Mission.class))).thenAnswer(inv -> inv.getArgument(0));

    Instant meeting = Instant.parse("2030-01-01T09:45:00Z");
    Instant plannedStart = Instant.parse("2030-01-01T10:00:00Z");
    Instant plannedEnd = plannedStart.plus(2, ChronoUnit.HOURS);

    Mission result =
        missionService.updateScheduleSection(
            missionId, meeting, plannedStart, plannedEnd, null, null, 5L);

    assertEquals(meeting, result.getMeetingTime());
    assertEquals(plannedStart, result.getPlannedStartTime());
    assertEquals(plannedEnd, result.getPlannedEndTime());
    assertEquals("Old name", result.getName());
    assertEquals(4L, result.getCoreVersion());
    assertEquals(6L, result.getScheduleVersion());
    assertEquals(6L, result.getFlagsVersion());
  }

  @Test
  void updateScheduleSection_whenActualEndTimeSet_clampsParticipantsViaSingleBulkUpdate() {
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    when(missionRepository.save(any(Mission.class))).thenAnswer(inv -> inv.getArgument(0));

    Instant actualStart = Instant.parse("2030-01-01T10:00:00Z");
    Instant actualEnd = Instant.parse("2030-01-01T12:00:00Z");

    missionService.updateScheduleSection(missionId, null, null, null, actualStart, actualEnd, 5L);

    verify(missionParticipantRepository).clampCheckedInEndTimes(missionId, actualEnd);
  }

  @Test
  void changingPlannedTimesWithUnchangedActualEndDoesNotWriteAttendance() {
    Instant actualStart = Instant.parse("2030-01-01T10:00:00Z");
    Instant actualEnd = actualStart.plus(2, ChronoUnit.HOURS);
    Instant plannedStart = actualStart.minus(1, ChronoUnit.HOURS);
    existing.setActualStartTime(actualStart);
    existing.setActualEndTime(actualEnd);
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    when(missionRepository.save(any(Mission.class))).thenAnswer(inv -> inv.getArgument(0));

    Mission saved =
        missionService.updateScheduleSection(
            missionId, null, plannedStart, null, actualStart, actualEnd, 5L);

    assertEquals(plannedStart, saved.getPlannedStartTime());
    verify(missionParticipantRepository, never()).clampCheckedInEndTimes(any(), any());
  }

  @Test
  void updateScheduleSection_shouldThrow409_whenScheduleVersionMismatch() {
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));

    when(missionRepository.bumpScheduleVersionIfMatches(missionId, 4L)).thenReturn(0);
    assertThrows(
        ObjectOptimisticLockingFailureException.class,
        () -> missionService.updateScheduleSection(missionId, null, null, null, null, null, 4L));
  }

  @Test
  void updateScheduleSection_shouldRejectInvalidTimeOrder() {
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));

    Instant plannedStart = Instant.parse("2030-01-01T12:00:00Z");
    Instant plannedEnd = Instant.parse("2030-01-01T10:00:00Z");

    assertThrows(
        IllegalArgumentException.class,
        () ->
            missionService.updateScheduleSection(
                missionId, null, plannedStart, plannedEnd, null, null, 5L));
  }

  @Test
  void updateFlagsSection_shouldFlipInternalFlag_whenFlagsVersionMatches() {
    existing.setOwningOrgUnit(mock(OrgUnit.class));
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    when(missionRepository.save(any(Mission.class))).thenAnswer(inv -> inv.getArgument(0));

    Mission result = missionService.updateFlagsSection(missionId, true, 6L);

    assertTrue(result.getIsInternal());
    assertEquals("Old name", result.getName());
    assertEquals(4L, result.getCoreVersion());
    assertEquals(5L, result.getScheduleVersion());
    assertEquals(7L, result.getFlagsVersion());
  }

  @Test
  void updateFlagsSection_shouldThrow409_whenFlagsVersionMismatch() {
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));

    when(missionRepository.bumpFlagsVersionIfMatches(missionId, 999L)).thenReturn(0);
    assertThrows(
        ObjectOptimisticLockingFailureException.class,
        () -> missionService.updateFlagsSection(missionId, true, 999L));
  }

  @Test
  void updateFlagsSection_shouldRejectInternal_whenMissionHasNoOwningOrgUnit() {
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));

    assertThrows(
        BadRequestException.class, () -> missionService.updateFlagsSection(missionId, true, 6L));
    assertFalse(existing.getIsInternal());
    verify(missionRepository, never()).save(any(Mission.class));
  }

  @Test
  void updateOwningOrgUnit_shouldRejectOwnerlessTarget_whenMissionIsInternal() {
    OrgUnit previous = mock(OrgUnit.class);
    existing.setOwningOrgUnit(previous);
    existing.setIsInternal(true);
    existing.setOwningOrgUnitVersion(0L);
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    when(orgUnitStampingService.resolveReassignTargetOrgUnit(null)).thenReturn(null);

    assertThrows(
        BadRequestException.class, () -> missionService.updateOwningOrgUnit(missionId, null, 0L));
    assertSame(previous, existing.getOwningOrgUnit());
    verify(missionRepository, never()).save(any(Mission.class));
  }

  @Test
  void sectionPatches_acrossDisjointSections_doNotInvalidateEachOther() {
    existing.setOwningOrgUnit(mock(OrgUnit.class));
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    when(missionRepository.save(any(Mission.class))).thenAnswer(inv -> inv.getArgument(0));

    Mission afterCore =
        missionService.updateCoreSection(
            missionId, "New name", null, null, "PLANNED", null, null, 4L);

    assertEquals(5L, afterCore.getCoreVersion());
    assertEquals(6L, afterCore.getFlagsVersion());

    Mission afterFlags = missionService.updateFlagsSection(missionId, true, 6L);

    assertEquals(5L, afterFlags.getCoreVersion());
    assertEquals(7L, afterFlags.getFlagsVersion());
    assertEquals("New name", afterFlags.getName());
    assertTrue(afterFlags.getIsInternal());
  }

  @Test
  void updateMissionOwner_shouldSucceed_whenOwnershipVersionMatches() {
    UUID newOwnerId = UUID.randomUUID();
    User newOwner = new User();
    newOwner.setId(newOwnerId);

    MissionOwnership ownership = new MissionOwnership();
    ownership.setId(UUID.randomUUID());
    ownership.setMission(existing);
    ownership.setVersion(3L);

    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    when(userRepository.findPlainById(newOwnerId)).thenReturn(Optional.of(newOwner));
    when(missionOwnershipRepository.findByMissionId(missionId)).thenReturn(Optional.of(ownership));
    when(missionOwnershipRepository.saveAndFlush(any(MissionOwnership.class)))
        .thenAnswer(inv -> flushOwnership(inv.getArgument(0)));

    Mission result = missionService.updateMissionOwner(missionId, newOwnerId, 3L);

    assertSame(existing, result);
    assertNotNull(result.getOwner());
    assertEquals(newOwnerId, result.getOwner().getId());
    assertEquals(4L, result.getOwnershipVersion());
    verify(missionRepository, never()).save(any(Mission.class));
  }

  /**
   * Stands in for Hibernate's flush of a {@code MissionOwnership}: an insert seeds the version at
   * {@code 0}, an update bumps it by one.
   *
   * @param row the row being flushed
   * @return the same row, versioned as the database would leave it
   */
  private static MissionOwnership flushOwnership(MissionOwnership row) {
    row.setVersion(row.getVersion() == null ? 0L : row.getVersion() + 1);
    return row;
  }

  @Test
  void updateMissionOwner_firstChange_materialisesTheRowWithTheOldOwnerAndEndsAtVersionOne() {
    User oldOwner = new User();
    oldOwner.setId(UUID.randomUUID());
    existing.setOwner(oldOwner);
    UUID newOwnerId = UUID.randomUUID();
    User newOwner = new User();
    newOwner.setId(newOwnerId);
    java.util.List<UUID> ownerAtEachFlush = new java.util.ArrayList<>();

    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    when(userRepository.findPlainById(newOwnerId)).thenReturn(Optional.of(newOwner));
    when(missionOwnershipRepository.findByMissionId(missionId)).thenReturn(Optional.empty());
    when(missionOwnershipRepository.saveAndFlush(any(MissionOwnership.class)))
        .thenAnswer(inv -> {
          MissionOwnership row = inv.getArgument(0);
          ownerAtEachFlush.add(row.getOwner().getId());
          return flushOwnership(row);
        });

    Mission result = missionService.updateMissionOwner(missionId, newOwnerId, 0L);

    assertEquals(java.util.List.of(oldOwner.getId(), newOwnerId), ownerAtEachFlush);
    assertEquals(1L, result.getOwnershipVersion());
    assertEquals(newOwnerId, result.getOwner().getId());
  }

  @Test
  void updateMissionOwner_shouldThrow409_whenNoRowYetButTheEchoIsNotZero() {
    UUID newOwnerId = UUID.randomUUID();
    User newOwner = new User();
    newOwner.setId(newOwnerId);

    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    when(userRepository.findPlainById(newOwnerId)).thenReturn(Optional.of(newOwner));
    when(missionOwnershipRepository.findByMissionId(missionId)).thenReturn(Optional.empty());

    assertThrows(
        ObjectOptimisticLockingFailureException.class,
        () -> missionService.updateMissionOwner(missionId, newOwnerId, 1L));
    verify(missionOwnershipRepository, never()).saveAndFlush(any(MissionOwnership.class));
  }

  @Test
  void updateMissionOwner_shouldThrow409_whenOwnershipVersionMismatch() {
    UUID newOwnerId = UUID.randomUUID();
    User newOwner = new User();
    newOwner.setId(newOwnerId);

    MissionOwnership ownership = new MissionOwnership();
    ownership.setId(UUID.randomUUID());
    ownership.setMission(existing);
    ownership.setVersion(3L);

    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    when(userRepository.findPlainById(newOwnerId)).thenReturn(Optional.of(newOwner));
    when(missionOwnershipRepository.findByMissionId(missionId)).thenReturn(Optional.of(ownership));

    assertThrows(
        ObjectOptimisticLockingFailureException.class,
        () -> missionService.updateMissionOwner(missionId, newOwnerId, 2L));
    verify(missionOwnershipRepository, never()).saveAndFlush(any(MissionOwnership.class));
    assertNull(existing.getOwner());
  }

  @Test
  void addSubMission_shouldRejectAnInactiveInheritedUnit() {
    Squadron inactiveUnit = new Squadron();
    inactiveUnit.setActive(false);
    existing.setOwningOrgUnit(inactiveUnit);
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    CreateSubMissionRequest request = mock(CreateSubMissionRequest.class);

    BadRequestException exception =
        assertThrows(
            BadRequestException.class, () -> missionService.addSubMission(missionId, request));

    assertEquals("error.org_unit.inactive_target", exception.getMessage());
    verify(missionRepository, never()).save(any(Mission.class));
  }

  @Test
  void updateOwningOrgUnit_shouldMoveFromAnInactiveUnitAndBumpOnlyItsCounter() {
    Squadron previous = squadron(UUID.randomUUID());
    previous.setActive(false);
    existing.setOwningOrgUnit(previous);
    UUID targetId = UUID.randomUUID();
    OrgUnit target = mock(OrgUnit.class);
    when(target.getKind()).thenReturn(OrgUnitKind.SQUADRON);
    when(target.getId()).thenReturn(targetId);
    existing.setOwningOrgUnitVersion(2L);
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    when(orgUnitStampingService.resolveReassignTargetOrgUnit(targetId)).thenReturn(target);
    when(missionRepository.save(any(Mission.class))).thenAnswer(inv -> inv.getArgument(0));

    Mission result = missionService.updateOwningOrgUnit(missionId, targetId, 2L);

    assertSame(target, result.getOwningOrgUnit());
    assertEquals(3L, result.getOwningOrgUnitVersion(), "owningOrgUnitVersion must be bumped");
    assertEquals(7L, result.getVersion(), "global Mission.version must stay untouched");
    assertEquals(4L, result.getCoreVersion(), "other section counters must stay untouched");
    ArgumentCaptor<AuditEventType> typeCaptor = ArgumentCaptor.forClass(AuditEventType.class);
    verify(auditService)
        .record(typeCaptor.capture(), eq(missionId), any(), isNull(), any(CharSequence.class));
    assertEquals(MissionAuditEventType.MISSION_OWNING_ORG_UNIT_CHANGED, typeCaptor.getValue());
  }

  @Test
  void updateOwningOrgUnit_shouldAllowOwnerlessTarget_whenResolverReturnsNull() {
    OrgUnit previous = mock(OrgUnit.class);
    when(previous.getKind()).thenReturn(OrgUnitKind.SQUADRON);
    when(previous.getId()).thenReturn(UUID.randomUUID());
    existing.setOwningOrgUnit(previous);
    existing.setOwningOrgUnitVersion(0L);
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    when(orgUnitStampingService.resolveReassignTargetOrgUnit(null)).thenReturn(null);
    when(missionRepository.save(any(Mission.class))).thenAnswer(inv -> inv.getArgument(0));

    Mission result = missionService.updateOwningOrgUnit(missionId, null, 0L);

    assertNull(result.getOwningOrgUnit(), "ownerless target clears owningOrgUnit");
    assertEquals(1L, result.getOwningOrgUnitVersion());
    verify(auditService)
        .record(
            eq(MissionAuditEventType.MISSION_OWNING_ORG_UNIT_CHANGED),
            eq(missionId),
            any(),
            isNull(),
            any(CharSequence.class));
  }

  @Test
  void updateOwningOrgUnit_shouldThrow409_whenOwningOrgUnitVersionMismatch() {
    existing.setOwningOrgUnitVersion(3L);
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));

    when(missionRepository.bumpOwningOrgUnitVersionIfMatches(missionId, 2L)).thenReturn(0);
    assertThrows(
        ObjectOptimisticLockingFailureException.class,
        () -> missionService.updateOwningOrgUnit(missionId, UUID.randomUUID(), 2L));
    verify(missionRepository, never()).save(any(Mission.class));
  }

  @Test
  void updateOwningOrgUnit_shouldPropagateAccessDenied_andNotPersist_whenTargetDisallowed() {
    UUID targetId = UUID.randomUUID();
    existing.setOwningOrgUnitVersion(0L);
    when(missionRepository.findById(missionId)).thenReturn(Optional.of(existing));
    when(orgUnitStampingService.resolveReassignTargetOrgUnit(targetId))
        .thenThrow(new AccessDeniedException("not assignable"));

    assertThrows(
        AccessDeniedException.class,
        () -> missionService.updateOwningOrgUnit(missionId, targetId, 0L));
    verify(missionRepository, never()).save(any(Mission.class));
  }

  @Test
  void updateOwningOrgUnit_shouldThrowNotFound_whenMissionMissing() {
    when(missionRepository.findById(missionId)).thenReturn(Optional.empty());

    assertThrows(
        NotFoundException.class,
        () -> missionService.updateOwningOrgUnit(missionId, UUID.randomUUID(), 0L));
  }
}
