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
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Who is in the circle of a mission that may see its loadouts (REQ-LOADOUT-033, REQ-TRADE-104). */
class LoadoutCircleTest {

  private static final UUID CALLER = UUID.randomUUID();
  private static final UUID SHIP = UUID.randomUUID();

  private final MissionParticipantRepository participants =
      mock(MissionParticipantRepository.class);
  private final ShipOwnershipRepository ships = mock(ShipOwnershipRepository.class);
  private final MissionAccessPolicy access = mock(MissionAccessPolicy.class);
  private final AuthHelperService callers = mock(AuthHelperService.class);
  private final LoadoutCircle circle = new LoadoutCircle(access, participants, ships, callers);
  private final Mission mission = new Mission();

  @ParameterizedTest
  @CsvSource({
    "PLANNED,  admin,          EVERY,   true",
    "COMPLETED,admin,          EVERY,   false",
    "CANCELLED,admin,          EVERY,   false",
    "PLANNED,  narrowed admin, OWN,     false",
    "PLANNED,  manager,        MISSION, true",
    "ACTIVE,   participant,    MISSION, true",
    "COMPLETED,manager,        OWN,     false",
    "CANCELLED,participant,    OWN,     false",
    "ACTIVE,   reader,         OWN,     false"
  })
  void theReachFollowsTheRoleAndTheEndOfTheMission(
      String status, String who, LoadoutReach reach, boolean live) {
    given(status, who);
    when(access.canSeeMission(mission)).thenReturn(true);

    assertThat(circle.sightOf(mission))
        .isEqualTo(new LoadoutSight(reach, reach == LoadoutReach.EVERY ? Set.of() : Set.of(SHIP)));
    assertThat(circle.readsLive(mission)).isEqualTo(live);
  }

  @ParameterizedTest
  @CsvSource({"admin", "manager", "participant"})
  void whoMayNotSeeTheMissionSeesOnlyTheirOwnShips(String who) {
    given("ACTIVE", who);

    assertThat(circle.sightOf(mission)).isEqualTo(new LoadoutSight(LoadoutReach.OWN, Set.of(SHIP)));
    assertThat(circle.readsLive(mission)).isFalse();
  }

  private void given(@NotNull String status, @NotNull String who) {
    mission.setId(UUID.randomUUID());
    mission.setStatus(status);
    when(callers.isAdmin()).thenReturn(who.endsWith("admin"));
    when(access.canManageLoadedMission(mission, null))
        .thenReturn(who.equals("admin") || who.equals("manager"));
    when(callers.currentUserId()).thenReturn(Optional.of(CALLER));
    when(ships.findIdsByOwnerId(CALLER)).thenReturn(Set.of(SHIP));
    when(participants.findByMissionIdAndUserId(mission.getId(), CALLER))
        .thenReturn(
            who.equals("participant") ? Optional.of(new MissionParticipant()) : Optional.empty());
  }
}
