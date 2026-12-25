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

import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionWithdrawalObserver;
import de.greluc.krt.profit.basetool.backend.mission.api.events.MissionNotices;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Takes back the plan notices of routes that will not be flown (REQ-TRADE-176). */
@Component
@RequiredArgsConstructor
class MissionRouteNotices implements MissionWithdrawalObserver {

  private final MissionRouteRepository routes;
  private final ApplicationEventPublisher events;
  private final UserService users;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void missionWithdrawn(@NotNull UUID missionId) {
    routes.findIdsByMissionId(missionId).forEach(route -> routeRemoved(missionId, route));
  }

  /**
   * Clears the open plan notices of one route.
   *
   * @param missionId the mission
   * @param routeId the route that leaves it
   */
  void routeRemoved(@NotNull UUID missionId, @NotNull UUID routeId) {
    events.publishEvent(MissionNotices.routePlanCleared(missionId, routeId, users.currentActor()));
  }
}
