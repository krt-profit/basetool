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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kStarmapFixtures.seen;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/**
 * A dismissed storage-place proposal records its audit event and then announces the admin starmap
 * page's section; a refused dismissal records and announces nothing (REQ-P4K-086, REQ-FE-010).
 */
class StarmapStorageProposalDismissalTest {

  private final StarmapObjectRepository objectRepository = mock(StarmapObjectRepository.class);
  private final StarmapVisibility visibility = mock(StarmapVisibility.class);
  private final UexStoragePlaceRows uexPlaceRows = mock(UexStoragePlaceRows.class);
  private final AuditRecorder auditRecorder = mock(AuditRecorder.class);
  private final CatalogueAdminLiveSync adminLiveSync = mock(CatalogueAdminLiveSync.class);

  private StarmapStorageProposals proposals;
  private StarmapObject object;

  @BeforeEach
  void setUp() {
    proposals =
        new StarmapStorageProposals(
            objectRepository,
            new StarmapObjectLocks(objectRepository),
            visibility,
            uexPlaceRows,
            auditRecorder,
            adminLiveSync);
    object = new StarmapObject();
    object.setId(UUID.randomUUID());
    object.setP4kUuid(UUID.randomUUID());
    object.setClassName("krt_outpost");
    object.setStarSystem("krtsystem");
    object.setHideInStarmap(false);
    object.setPositionX(1.0);
    object.setPositionY(2.0);
    object.setPositionZ(3.0);
    object.setStorageSlots(1);
    when(objectRepository.lockByIdIn(List.of(object.getId()))).thenReturn(List.of(object));
    when(visibility.liveSystems()).thenReturn(Set.of("krtsystem"));
  }

  @Test
  void aDismissal_isAuditedAndThenAnnounced() {
    when(objectRepository.isStorageProposalCandidate(object.getId())).thenReturn(true);
    when(objectRepository.dismissStorageProposal(object.getId())).thenReturn(1);

    proposals.dismiss(seen(object));

    InOrder order = inOrder(objectRepository, auditRecorder, adminLiveSync);
    order.verify(objectRepository).dismissStorageProposal(object.getId());
    order
        .verify(auditRecorder)
        .record(
            eq(CatalogueAuditEventType.CATALOGUE_STORAGE_PLACE_PROPOSAL_DISMISSED),
            eq(object.getId()),
            eq("krt_outpost"),
            isNull(),
            any());
    order.verify(adminLiveSync).storageProposalsChanged();
  }

  @Test
  void aProposalDismissedMeanwhile_isRefused_withoutAuditOrAnnouncement() {
    when(objectRepository.isStorageProposalCandidate(object.getId())).thenReturn(true);
    when(objectRepository.dismissStorageProposal(object.getId())).thenReturn(0);

    assertThatThrownBy(() -> proposals.dismiss(seen(object)))
        .isInstanceOf(BusinessConflictException.class);

    verifyNoInteractions(auditRecorder, adminLiveSync);
  }

  @Test
  void anObjectWhoseIdStandsForAnotherOneByNow_isRefused_withoutWritingIt() {
    when(objectRepository.isStorageProposalCandidate(object.getId())).thenReturn(true);

    assertThatThrownBy(
            () -> proposals.dismiss(new SeenStarmapObject(object.getId(), UUID.randomUUID())))
        .isInstanceOf(BusinessConflictException.class);

    verify(objectRepository, never()).dismissStorageProposal(any());
    verifyNoInteractions(auditRecorder, adminLiveSync);
  }

  @Test
  void anObjectWithoutAnOpenProposal_isRefused_withoutWritingIt() {
    when(objectRepository.isStorageProposalCandidate(object.getId())).thenReturn(false);

    assertThatThrownBy(() -> proposals.dismiss(seen(object)))
        .isInstanceOf(BusinessConflictException.class);

    verify(objectRepository, never()).dismissStorageProposal(any());
    verifyNoInteractions(auditRecorder, adminLiveSync);
  }
}
