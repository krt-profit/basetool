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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutReach;
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutSight;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteMission;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The routes of a mission that is over are frozen (REQ-TRADE-197). */
class MissionRouteFreezeTest {

  private static final UUID MISSION = UUID.randomUUID();

  @Test
  void theEndAndTheReopeningOfAMissionRefreshItsOpenPages() {
    TradeRouteLiveSync liveSync = mock(TradeRouteLiveSync.class);

    new MissionRouteFreeze(liveSync).finishedChanged(MISSION);

    verify(liveSync).missionRoutesChanged(MISSION, null);
  }

  @Test
  void onlyAMissionThatIsOverIsRefused() {
    RouteMission open = mission(false);

    assertThat(MissionRouteFreeze.requireOpen(open)).isSameAs(open);
    assertThatThrownBy(() -> MissionRouteFreeze.requireOpen(mission(true)))
        .isInstanceOf(TradeRouteProblemException.class)
        .hasMessage("error.traderoute.mission.finished");
  }

  private static RouteMission mission(boolean finished) {
    return new RouteMission(
        MISSION, "Haul", null, 0, finished, true, new LoadoutSight(LoadoutReach.MISSION, Set.of()));
  }
}
