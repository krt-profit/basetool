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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.hangar.api.HangarMetricNames;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeavesMissionsObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.UserErasureParticipant.Erased;
import de.greluc.krt.profit.basetool.backend.platform.api.UserErasureParticipant.Phase;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The hangar's part of the account deletion. */
@ExtendWith(MockitoExtension.class)
class HangarUserErasureTest {

  @Mock private ShipRepository shipRepository;
  @Mock private ShipLeavesMissionsObserver shipLeavesMissionsObserver;
  @Mock private HangarUnitLiveSync unitLiveSync;
  @Mock private LoanerLocks loanerLocks;
  @Mock private LoanerRowRepository loanerRows;

  private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
  private final UUID userId = UUID.randomUUID();
  private final UUID adminId = UUID.randomUUID();

  private HangarUserErasure participant;

  @BeforeEach
  void setUp() {
    participant =
        new HangarUserErasure(
            shipRepository,
            shipLeavesMissionsObserver,
            unitLiveSync,
            loanerLocks,
            loanerRows,
            new LoanerMetrics(meterRegistry));
  }

  @Test
  void runsInTheDeletePhaseAtItsPosition() {
    assertThat(participant.phase()).isEqualTo(Phase.DELETE);
    assertThat(participant.position()).isEqualTo(30);
  }

  @Test
  void preparingTakesTheMembersLoanerLocks_andThenTheirShips() {
    participant.prepareErasure(userId);

    InOrder order = inOrder(loanerLocks, shipRepository);
    order.verify(loanerLocks).forMembers(List.of(userId));
    order.verify(shipRepository).lockIdsOwnedBy(List.of(userId));
    verifyNoMoreInteractions(shipRepository);
  }

  @Test
  void deletesTheShipsOfTheMemberReportsTheCountAndTellsTheirUnits() {
    UUID unit = UUID.randomUUID();
    when(shipRepository.findOrgUnitIdsByOwnerId(userId)).thenReturn(List.of(unit));
    when(shipRepository.deleteByOwnerId(userId)).thenReturn(7);

    assertThat(participant.erase(userId, adminId)).isEqualTo(Map.of(Erased.SHIPS, 7));
    verify(shipRepository).deleteByOwnerId(userId);
    verify(unitLiveSync).unitsChanged(List.of(unit));
  }

  @Test
  void countsTheMembersLoanersAsRemovedByTheErasure() {
    when(loanerRows.countLoanersOf(userId)).thenReturn(2L);
    when(shipRepository.deleteByOwnerId(userId)).thenReturn(5);

    participant.erase(userId, adminId);

    assertThat(removedByErasure()).isEqualTo(2.0);
  }

  @Test
  void releasesTheShipsFromTheirMissionUnitsBeforeDeletingThem() {
    when(shipRepository.deleteByOwnerId(userId)).thenReturn(2);

    participant.erase(userId, adminId);

    InOrder order = inOrder(shipLeavesMissionsObserver, shipRepository);
    order.verify(shipLeavesMissionsObserver).beforeOwnerShipsDelete(userId);
    order.verify(shipRepository).deleteByOwnerId(userId);
    verify(shipLeavesMissionsObserver, never()).shipLeaves(any(), any());
  }

  @Test
  void announcesNothingWhenTheMemberHadNoShips() {
    when(shipRepository.deleteByOwnerId(userId)).thenReturn(0);

    assertThat(participant.erase(userId, adminId)).isEqualTo(Map.of(Erased.SHIPS, 0));
    verifyNoInteractions(unitLiveSync);
    assertThat(removedByErasure()).isZero();
  }

  private double removedByErasure() {
    return meterRegistry
        .get(HangarMetricNames.LOANER_CHANGES)
        .tag(HangarMetricNames.TAG_TRIGGER, LoanerTrigger.ERASURE.tag())
        .tag(HangarMetricNames.TAG_CHANGE, HangarMetricNames.LOANER_CHANGE_REMOVED)
        .counter()
        .count();
  }
}
