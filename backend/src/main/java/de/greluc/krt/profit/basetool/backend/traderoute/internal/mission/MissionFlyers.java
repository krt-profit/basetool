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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import de.greluc.krt.profit.basetool.backend.mission.api.MissionPart;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteMission;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Answers for the mission's pages and for every write alike who flies its routes. */
@Component
@RequiredArgsConstructor
class MissionFlyers {

  private final MissionRouteBoard missions;
  private final AuthHelperService callers;

  /**
   * Describes the caller.
   *
   * @param mission the mission as the caller reads it
   * @return what they fly
   */
  @NotNull
  MissionFlyer caller(@NotNull RouteMission mission) {
    return callers
        .currentUserId()
        .map(member -> of(mission, member))
        .orElseGet(() -> new MissionFlyer(mission.manageable(), Set.of()));
  }

  /**
   * Describes a caller by their id.
   *
   * @param mission the mission as the caller reads it
   * @param memberId the caller
   * @return what they fly
   */
  @NotNull
  MissionFlyer of(@NotNull RouteMission mission, @NotNull UUID memberId) {
    return mission.manageable()
        ? new MissionFlyer(true, Set.of())
        : withoutRoles(mission.id(), memberId);
  }

  /**
   * Describes a member outside a request, where no role counts.
   *
   * @param missionId the mission
   * @param memberId the member
   * @return what they fly
   */
  @NotNull
  MissionFlyer withoutRoles(@NotNull UUID missionId, @NotNull UUID memberId) {
    MissionPart part = missions.partOf(missionId, memberId);
    return new MissionFlyer(part.leads(), part.unitIds());
  }
}
