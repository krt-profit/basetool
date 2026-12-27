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

import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.loadout.api.AssignedShip;
import de.greluc.krt.profit.basetool.backend.loadout.api.MissionCircleShips;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipantRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The managers and registered participants of an open mission, as far as they can see it. */
@Component
@RequiredArgsConstructor
class MissionCircle implements MissionCircleShips {

  private final MissionRepository missions;
  private final MissionParticipantRepository participants;
  private final MissionAccessPolicy access;
  private final AuthHelperService authHelper;
  private final MissionLoadoutChoiceRepository choices;

  @Override
  @Transactional(readOnly = true)
  public void requireReader(@NotNull UUID missionId) {
    Entities.require(
        missions.findByIdForAuthorization(missionId).filter(this::reads), "Mission not found");
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull List<AssignedShip> shipsOf(@NotNull UUID missionId) {
    requireReader(missionId);
    UUID reader = authHelper.currentUserId().orElse(null);
    return choices.findCircleShipsOf(missionId).stream().map(ship -> ship.shownTo(reader)).toList();
  }

  private boolean reads(@NotNull Mission mission) {
    return !UnitShipRelease.isFinished(mission.getStatus())
        && access.canSeeMission(mission)
        && (access.canManageLoadedMission(mission, authHelper.rawAuthentication())
            || participates(mission.getId()));
  }

  private boolean participates(@NotNull UUID missionId) {
    return authHelper
        .currentUserId()
        .flatMap(user -> participants.findByMissionIdAndUserId(missionId, user))
        .isPresent();
  }
}
