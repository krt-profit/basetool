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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.HangarAuditEventType;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarRelocationGuard.LockedShips;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.scope.api.AccessGateService;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.scope.api.ScopePredicate;
import de.greluc.krt.profit.basetool.backend.support.GrantedShipLocks;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/**
 * The fitted reset clears the ships of the units the caller reaches as officer, leaves out the
 * ships a pending relocation keeps from the caller and tells each owner once (REQ-HANGAR-007,
 * REQ-PATCH-023).
 */
@ExtendWith(MockitoExtension.class)
class HangarFittedResetServiceTest {

  private static final ActorRef ACTOR = new ActorRef(UUID.randomUUID(), "Ada");

  @Mock private ShipRepository shipRepository;
  @Mock private RequestScopeResolver requestScopeResolver;
  @Mock private AccessGateService accessGateService;
  @Mock private AuditRecorder auditRecorder;
  @Mock private ApplicationEventPublisher eventPublisher;
  @Mock private UserService userService;
  @Mock private HangarUnitLiveSync unitLiveSync;
  @Mock private HangarRelocationGuard relocationGuard;

  private HangarFittedResetService service;

  @BeforeEach
  void setUp() {
    service =
        new HangarFittedResetService(
            shipRepository,
            new GrantedShipLocks(),
            requestScopeResolver,
            accessGateService,
            auditRecorder,
            eventPublisher,
            userService,
            unitLiveSync,
            relocationGuard);
    lenient().when(relocationGuard.lockedFor(any())).thenReturn(LockedShips.NONE);
  }

  private List<NoticeEvent> published(int expected) {
    ArgumentCaptor<Object> captured = ArgumentCaptor.forClass(Object.class);
    verify(eventPublisher, times(expected)).publishEvent(captured.capture());
    return captured.getAllValues().stream().map(NoticeEvent.class::cast).toList();
  }

  @Test
  void resettingTheFittedMarksTellsEachOwnerOnceWithTheirCount() {
    UUID first = UUID.randomUUID();
    UUID second = UUID.randomUUID();
    ShipRepository.OwnerShipCount a = mock(ShipRepository.OwnerShipCount.class);
    ShipRepository.OwnerShipCount b = mock(ShipRepository.OwnerShipCount.class);
    when(a.getOwnerId()).thenReturn(first);
    when(a.getShipCount()).thenReturn(3L);
    when(b.getOwnerId()).thenReturn(second);
    when(b.getShipCount()).thenReturn(1L);
    when(requestScopeResolver.currentScopePredicate())
        .thenReturn(new ScopePredicate(false, null, Set.of()));
    when(shipRepository.countFittedByOwnerScoped(false, null, Set.of(), Set.of(), null))
        .thenReturn(List.of(a, b));
    when(shipRepository.resetAllFittedScoped(false, null, Set.of(), Set.of(), null)).thenReturn(4);
    UUID unit = UUID.randomUUID();
    when(shipRepository.findFittedOrgUnitIdsScoped(false, null, Set.of(), Set.of(), null))
        .thenReturn(List.of(unit));
    when(userService.currentActor()).thenReturn(ACTOR);

    service.resetAllFittedStatus();

    verify(unitLiveSync).unitsChanged(List.of(unit));

    List<NoticeEvent> sent = published(2);
    assertEquals(first, sent.get(0).contextRecipientUserId());
    assertEquals("3", sent.get(0).renderParams().get("count"));
    assertEquals(second, sent.get(1).contextRecipientUserId());
    assertEquals(NotificationEventType.HANGAR_FITTED_RESET_FOR_OWNER, sent.get(1).eventType());
  }

  @Test
  void theNoticesCountTheShipsAsTheLockFoundThem() {
    UUID owner = UUID.randomUUID();
    ShipRepository.OwnerShipCount before = mock(ShipRepository.OwnerShipCount.class);
    ShipRepository.OwnerShipCount locked = mock(ShipRepository.OwnerShipCount.class);
    when(before.getOwnerId()).thenReturn(owner);
    when(locked.getOwnerId()).thenReturn(owner);
    when(locked.getShipCount()).thenReturn(1L);
    when(requestScopeResolver.currentScopePredicate())
        .thenReturn(new ScopePredicate(false, null, Set.of()));
    when(shipRepository.countFittedByOwnerScoped(false, null, Set.of(), Set.of(), null))
        .thenReturn(List.of(before));
    when(shipRepository.lockFittedScoped(false, null, Set.of(), Set.of(), null))
        .thenAnswer(_ -> {
          when(shipRepository.countFittedByOwnerScoped(false, null, Set.of(), Set.of(), null))
              .thenReturn(List.of(locked));
          return List.of();
        });
    when(shipRepository.resetAllFittedScoped(false, null, Set.of(), Set.of(), null)).thenReturn(1);
    when(userService.currentActor()).thenReturn(ACTOR);

    service.resetAllFittedStatus();

    assertEquals("1", published(1).getFirst().renderParams().get("count"));
  }

  @Test
  void resetAllFittedStatus_unpinnedOfficer_resetsOnlyTheUnitsInReach() {
    UUID reachedUnit = UUID.randomUUID();
    UUID foreignUnit = UUID.randomUUID();
    when(requestScopeResolver.currentScopePredicate())
        .thenReturn(new ScopePredicate(false, null, Set.of(reachedUnit, foreignUnit)));
    when(accessGateService.canActAsOfficerIn(reachedUnit)).thenReturn(true);
    when(accessGateService.canActAsOfficerIn(foreignUnit)).thenReturn(false);
    when(shipRepository.resetAllFittedScoped(false, null, Set.of(reachedUnit), Set.of(), null))
        .thenReturn(2);
    when(userService.currentActor()).thenReturn(ACTOR);

    service.resetAllFittedStatus();

    verify(shipRepository).resetAllFittedScoped(false, null, Set.of(reachedUnit), Set.of(), null);
  }

  @Test
  void resetAllFittedStatus_pinnedUnit_resetsThePinnedUnitOnly() {
    UUID pinned = UUID.randomUUID();
    when(requestScopeResolver.currentScopePredicate())
        .thenReturn(new ScopePredicate(false, pinned, Set.of(UUID.randomUUID())));
    when(accessGateService.canActAsOfficerIn(pinned)).thenReturn(true);
    when(shipRepository.resetAllFittedScoped(false, null, Set.of(pinned), Set.of(), null))
        .thenReturn(0);

    service.resetAllFittedStatus();

    verify(shipRepository).resetAllFittedScoped(false, null, Set.of(pinned), Set.of(), null);
  }

  @Test
  void resetAllFittedStatus_adminAllScope_staysUnnarrowed() {
    when(requestScopeResolver.currentScopePredicate())
        .thenReturn(new ScopePredicate(true, null, Set.of()));
    when(shipRepository.resetAllFittedScoped(true, null, Set.of(), Set.of(), null)).thenReturn(0);

    service.resetAllFittedStatus();

    verify(shipRepository).resetAllFittedScoped(true, null, Set.of(), Set.of(), null);
    verify(accessGateService, never()).canActAsOfficerIn(any());
  }

  @Test
  void resetAllFittedStatus_leavesOutTheShipsTheRelocationLockKeepsFromTheCaller() {
    UUID lockedOwner = UUID.randomUUID();
    Instant liveAt = Instant.parse("2026-01-01T00:00:00Z");
    ShipRepository.OwnerShipCount fitted = mock(ShipRepository.OwnerShipCount.class);
    when(fitted.getOwnerId()).thenReturn(lockedOwner);
    when(requestScopeResolver.currentScopePredicate())
        .thenReturn(new ScopePredicate(false, null, Set.of()));
    when(shipRepository.countFittedByOwnerScoped(false, null, Set.of(), Set.of(), null))
        .thenReturn(List.of(fitted));
    when(relocationGuard.lockedFor(List.of(lockedOwner)))
        .thenReturn(new LockedShips(Set.of(lockedOwner), liveAt));
    when(shipRepository.countFittedByOwnerScoped(
            false, null, Set.of(), Set.of(lockedOwner), liveAt))
        .thenReturn(List.of());
    when(shipRepository.resetAllFittedScoped(false, null, Set.of(), Set.of(lockedOwner), liveAt))
        .thenReturn(0);

    service.resetAllFittedStatus();

    verify(shipRepository)
        .findFittedOrgUnitIdsScoped(false, null, Set.of(), Set.of(lockedOwner), liveAt);
    verify(shipRepository).resetAllFittedScoped(false, null, Set.of(), Set.of(lockedOwner), liveAt);
    verifyNoInteractions(auditRecorder);
  }

  @Test
  void resetAllFittedStatus_recordsOnlyWhenShipsChanged() {
    when(requestScopeResolver.currentScopePredicate())
        .thenReturn(new ScopePredicate(false, null, Set.of()));
    when(shipRepository.resetAllFittedScoped(false, null, Set.of(), Set.of(), null))
        .thenReturn(0, 4);
    lenient().when(userService.currentActor()).thenReturn(ACTOR);

    service.resetAllFittedStatus();
    verifyNoInteractions(auditRecorder);

    service.resetAllFittedStatus();
    verify(auditRecorder)
        .record(eq(HangarAuditEventType.HANGAR_FITTED_RESET), isNull(), isNull(), isNull(), any());
  }
}
