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
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipantRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionPlanNotices;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Sends the plan notices to the registered participants. */
@Service
@RequiredArgsConstructor
class MissionPlanNoticeService implements MissionPlanNotices {

  private final MissionRepository missions;
  private final MissionUnitRepository units;
  private final MissionParticipantRepository participants;
  private final MissionNotificationPublisher publisher;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void planChanged(
      @NotNull UUID missionId,
      @NotNull UUID routeId,
      int position,
      @NotNull Collection<UUID> unitIds) {
    Set<UUID> roster = participants.findRegisteredUserIdsByMission(missionId);
    Set<UUID> recipients =
        units.findBoardByMissionId(missionId).stream()
            .filter(unit -> unitIds.contains(unit.getId()))
            .flatMap(UnitMembers::ownerAndCrewOf)
            .filter(roster::contains)
            .collect(Collectors.toUnmodifiableSet());
    if (!recipients.isEmpty()) {
      publisher.routePlanChanged(
          Entities.require(missions.findById(missionId), "Mission not found"),
          routeId,
          position,
          recipients);
    }
  }
}
