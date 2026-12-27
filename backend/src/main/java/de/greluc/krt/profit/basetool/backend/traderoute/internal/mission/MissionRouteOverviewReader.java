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

import de.greluc.krt.profit.basetool.backend.traderoute.api.MissionRouteOverview;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MissionRouteOverviews;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSwitch;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the stored figures of several missions' routes with one query. */
@Service
@RequiredArgsConstructor
class MissionRouteOverviewReader implements MissionRouteOverviews {

  private final MissionRouteRepository routes;
  private final TradeRouteSwitch tool;

  @NotNull
  @Unmodifiable
  @Override
  @Transactional(readOnly = true)
  public Map<UUID, List<MissionRouteOverview>> ofMissions(@NotNull Collection<UUID> missionIds) {
    if (missionIds.isEmpty() || !tool.isEnabled()) {
      return Map.of();
    }
    return Collections.unmodifiableMap(
        routes.findOverviews(missionIds).stream()
            .collect(
                Collectors.groupingBy(
                    RouteOfMission::missionId,
                    Collectors.mapping(
                        RouteOfMission::overview, Collectors.toUnmodifiableList()))));
  }

  /**
   * The stored figures of a route with the mission that holds it.
   *
   * @param missionId the mission
   * @param overview the figures
   */
  record RouteOfMission(@NotNull UUID missionId, @NotNull MissionRouteOverview overview) {}
}
