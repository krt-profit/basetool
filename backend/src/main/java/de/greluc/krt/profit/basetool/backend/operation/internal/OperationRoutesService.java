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

package de.greluc.krt.profit.basetool.backend.operation.internal;

import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionVisibility;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MissionRouteOverview;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MissionRouteOverviews;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lists the trade routes of an operation's missions (REQ-TRADE-104). */
@Service
@RequiredArgsConstructor
public class OperationRoutesService {

  private static final Comparator<Mission> BY_START =
      Comparator.comparing(
              Mission::getPlannedStartTime, Comparator.nullsLast(Comparator.naturalOrder()))
          .thenComparing(Mission::getName)
          .thenComparing(Mission::getId);

  private final OperationRepository operations;
  private final MissionVisibility visibility;
  private final MissionRouteOverviews routes;

  /**
   * Lists the routes of each linked mission the caller may see. A mission they may not see is left
   * out, name included.
   *
   * @param operationId the operation
   * @return the missions that hold routes, the earliest first
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no operation
   *     matches the id
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<OperationMissionRoutesDto> routesOf(@NotNull UUID operationId) {
    Operation operation = Entities.require(operations.findById(operationId), "Operation not found");
    List<Mission> visible =
        operation.getMissions().stream()
            .filter(visibility::canSeeMission)
            .sorted(BY_START)
            .toList();
    Map<UUID, List<MissionRouteOverview>> found =
        routes.ofMissions(visible.stream().map(Mission::getId).toList());
    return visible.stream()
        .filter(mission -> found.containsKey(mission.getId()))
        .map(mission ->
            new OperationMissionRoutesDto(
                mission.getId(), mission.getName(), found.getOrDefault(mission.getId(), List.of())))
        .toList();
  }
}
