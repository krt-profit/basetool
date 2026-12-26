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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOwnershipRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutReach;
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutSight;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipantRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.UserMapper;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What a reader of a mission's routes may see of the loadouts (REQ-TRADE-104). */
class MissionRouteBoardServiceTest {

  private static final UUID CALLER = UUID.randomUUID();
  private static final UUID SHIP = UUID.randomUUID();

  private final MissionRepository missions = mock(MissionRepository.class);
  private final MissionParticipantRepository participants =
      mock(MissionParticipantRepository.class);
  private final ShipOwnershipRepository ships = mock(ShipOwnershipRepository.class);
  private final MissionAccessPolicy access = mock(MissionAccessPolicy.class);
  private final AuthHelperService callers = mock(AuthHelperService.class);
  private final MissionRouteBoardService board =
      new MissionRouteBoardService(
          missions,
          mock(MissionUnitRepository.class),
          participants,
          ships,
          access,
          callers,
          mock(UserMapper.class),
          mock(MissionNotificationPublisher.class));

  @ParameterizedTest
  @CsvSource({
    "PLANNED,true,false,false,EVERY",
    "COMPLETED,true,true,true,EVERY",
    "PLANNED,false,true,false,MISSION",
    "ACTIVE,false,false,true,MISSION",
    "COMPLETED,false,true,true,OWN",
    "CANCELLED,false,true,true,OWN",
    "ACTIVE,false,false,false,OWN"
  })
  void theReachFollowsTheRoleAndTheEndOfTheMission(
      String status, boolean admin, boolean manages, boolean registered, LoadoutReach reach) {
    Mission mission = new Mission();
    mission.setId(UUID.randomUUID());
    mission.setName("Haul");
    mission.setStatus(status);
    when(missions.findById(mission.getId())).thenReturn(Optional.of(mission));
    when(access.canSeeMission(mission)).thenReturn(true);
    when(access.canManageLoadedMission(mission, null)).thenReturn(manages);
    when(callers.isAdmin()).thenReturn(admin);
    when(callers.currentUserId()).thenReturn(Optional.of(CALLER));
    when(ships.findIdsByOwnerId(CALLER)).thenReturn(Set.of(SHIP));
    when(participants.findByMissionIdAndUserId(mission.getId(), CALLER))
        .thenReturn(registered ? Optional.of(new MissionParticipant()) : Optional.empty());

    assertThat(board.readable(mission.getId()).loadouts())
        .isEqualTo(new LoadoutSight(reach, admin ? Set.of() : Set.of(SHIP)));
  }
}
