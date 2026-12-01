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

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import de.greluc.krt.profit.basetool.backend.hangar.api.HangarLiveSync;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Another module announces a member's changed ships through the hangar's helper, which builds the
 * member's own hangar room (REQ-FE-015, ADR-0260).
 */
class HangarOwnLiveSyncTest {

  private static final UUID MEMBER = UUID.fromString("5c1e7a2b-3d4f-4a6b-8c9d-0e1f2a3b4c5d");

  @Test
  void aShipChangeAnnouncesTheShipsSectionOfTheMembersOwnHangarAfterCommit() {
    LiveSyncPublisher publisher = mock(LiveSyncPublisher.class);
    HangarLiveSync liveSync = new HangarOwnLiveSync(publisher);

    liveSync.shipsChanged(MEMBER);

    verify(publisher)
        .publishAfterCommit(
            LiveSyncTopic.of(LiveSyncTopicClass.HANGAR_OWN, MEMBER), List.of("ships"));
    verifyNoMoreInteractions(publisher);
  }
}
