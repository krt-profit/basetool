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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutReach;
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutSight;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.UserMapper;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

/** Who reads and who manages the routes of a mission (REQ-TRADE-104). */
class MissionRouteBoardServiceTest {

  private final MissionRepository missions = mock(MissionRepository.class);
  private final MissionAccessPolicy access = mock(MissionAccessPolicy.class);
  private final LoadoutCircle circle = mock(LoadoutCircle.class);
  private final MissionRouteBoardService board =
      new MissionRouteBoardService(
          missions,
          mock(MissionUnitRepository.class),
          access,
          circle,
          mock(AuthHelperService.class),
          mock(UserMapper.class),
          mock(UserRepository.class));
  private final Mission mission = new Mission();

  @BeforeEach
  void setUp() {
    mission.setId(UUID.randomUUID());
    mission.setName("Haul");
    mission.setStatus("PLANNED");
    when(missions.findById(mission.getId())).thenReturn(Optional.of(mission));
  }

  @Test
  void aReaderIsToldWhichLoadoutsTheCircleGivesThem() {
    LoadoutSight sight = new LoadoutSight(LoadoutReach.OWN, Set.of(UUID.randomUUID()));
    when(access.canSeeMission(mission)).thenReturn(true);
    when(circle.sightOf(mission)).thenReturn(sight);

    assertThat(board.readable(mission.getId()).loadouts()).isEqualTo(sight);
  }

  @Test
  void whoManagesButDoesNotSeeTheMissionIsRefused() {
    when(access.canManageLoadedMission(mission, null)).thenReturn(true);

    assertThatThrownBy(() -> board.manageable(mission.getId()))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> board.readable(mission.getId()))
        .isInstanceOf(AccessDeniedException.class);
  }
}
