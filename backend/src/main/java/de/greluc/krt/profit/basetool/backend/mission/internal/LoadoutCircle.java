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

import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOwnershipRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutReach;
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutSight;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipantRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Decides whose loadouts the caller may see in a mission (REQ-LOADOUT-033, REQ-TRADE-104). The
 * circle of a mission are its managers and registered participants, as far as they can see it. An
 * admin who narrowed their view to a unit is one here where they may manage the mission from there
 * (REQ-ORG-032).
 */
@Component
@RequiredArgsConstructor
class LoadoutCircle {

  private final MissionAccessPolicy access;
  private final MissionParticipantRepository participants;
  private final ShipOwnershipRepository ships;
  private final AuthHelperService callers;

  /**
   * Whether the caller may see what the ships of a mission fly with now.
   *
   * @param mission the mission
   * @return {@code false} for everybody once the mission is finished
   */
  boolean readsLive(@NotNull Mission mission) {
    return !UnitShipRelease.isFinished(mission.getStatus()) && reachOf(mission) != LoadoutReach.OWN;
  }

  /**
   * Tells which loadouts of the ships in a stored plan the caller may see.
   *
   * @param mission a mission the caller may see
   * @return their reach with the ships they own
   */
  @NotNull
  LoadoutSight sightOf(@NotNull Mission mission) {
    LoadoutReach reach = reachOf(mission);
    return new LoadoutSight(
        reach,
        reach == LoadoutReach.EVERY
            ? Set.of()
            : callers.currentUserId().map(ships::findIdsByOwnerId).orElse(Set.of()));
  }

  @NotNull
  private LoadoutReach reachOf(@NotNull Mission mission) {
    if (!access.canSeeMission(mission)) {
      return LoadoutReach.OWN;
    }
    boolean manages = access.canManageLoadedMission(mission, callers.rawAuthentication());
    if (manages && callers.isAdmin()) {
      return LoadoutReach.EVERY;
    }
    return !UnitShipRelease.isFinished(mission.getStatus())
            && (manages || participates(mission.getId()))
        ? LoadoutReach.MISSION
        : LoadoutReach.OWN;
  }

  private boolean participates(@NotNull UUID missionId) {
    return callers
        .currentUserId()
        .flatMap(caller -> participants.findByMissionIdAndUserId(missionId, caller))
        .isPresent();
  }
}
