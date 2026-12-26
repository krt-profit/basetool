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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import de.greluc.krt.profit.basetool.backend.platform.api.UserErasureParticipant.Phase;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The locks the job orders take for the account deletion. */
@ExtendWith(MockitoExtension.class)
class JobOrderUserErasureLockTest {

  @Mock private JobOrderMoneyIdentityLock locks;

  @InjectMocks private JobOrderUserErasureLock participant;

  @Test
  void runsAfterTheMissionsAndBeforeTheRoutes() {
    assertThat(participant.phase()).isEqualTo(Phase.DELETE);
    assertThat(participant.position()).isEqualTo(7);
  }

  @Test
  void locksTheMoneyOfTheMemberAndErasesNothing() {
    UUID member = UUID.randomUUID();

    participant.prepareErasure(member);

    assertThat(participant.erase(member, UUID.randomUUID())).isEmpty();
    verify(locks).lockAccounts(member);
    verifyNoMoreInteractions(locks);
  }
}
