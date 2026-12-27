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
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.UserErasureParticipant.Phase;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The locks the mission module takes for the account deletion. */
@ExtendWith(MockitoExtension.class)
class MissionUserErasureLockTest {

  @Mock private MissionRepository missions;
  @Mock private MissionUnitRepository units;

  @InjectMocks private MissionUserErasureLock participant;

  @Test
  void runsBeforeEveryPurge() {
    assertThat(participant.phase()).isEqualTo(Phase.DELETE);
    assertThat(participant.position()).isEqualTo(5);
  }

  @Test
  void locksTheMissionsThenTheirUnitsAndErasesNothing() {
    UUID member = UUID.randomUUID();

    participant.prepareErasure(member);

    assertThat(participant.erase(member, UUID.randomUUID())).isEmpty();
    InOrder order = inOrder(missions, units);
    order.verify(missions).lockAllLedBy(List.of(member));
    order.verify(units).lockAllOfMembers(List.of(member));
    verifyNoMoreInteractions(missions, units);
  }
}
