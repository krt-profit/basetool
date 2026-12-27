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

import de.greluc.krt.profit.basetool.backend.mission.api.MissionStatusObserver;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteMission;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Keeps the routes of a completed or cancelled mission as they were planned (REQ-TRADE-197). */
@Component
@RequiredArgsConstructor
class MissionRouteFreeze implements MissionStatusObserver {

  private final TradeRouteLiveSync liveSync;

  /** Refreshes the open pages of the mission, whose routes are frozen or computed again. */
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void finishedChanged(@NotNull UUID missionId) {
    liveSync.missionRoutesChanged(missionId, null);
  }

  /**
   * Refuses what computes, stores, adds or flies a route while the mission is over.
   *
   * @param mission the mission
   * @return the same mission
   * @throws TradeRouteProblemException when it is completed or cancelled
   */
  @NotNull
  static RouteMission requireOpen(@NotNull RouteMission mission) {
    if (mission.finished()) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_MISSION_FINISHED, "error.traderoute.mission.finished");
    }
    return mission;
  }
}
