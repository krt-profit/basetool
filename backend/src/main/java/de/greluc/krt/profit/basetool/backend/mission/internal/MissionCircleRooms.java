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

import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.loadout.api.MissionCircleLiveSync;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The rooms in which the circle of a mission hears that a loadout changed. They are apart from the
 * room of the mission, which readers outside the circle hear too (REQ-LOADOUT-048).
 */
@Component
@RequiredArgsConstructor
class MissionCircleRooms implements MissionCircleLiveSync {

  private static final List<String> LOADOUTS = List.of("loadouts");

  private final MissionLoadoutChoiceRepository choices;
  private final LiveSyncPublisher liveSync;

  @Override
  @Transactional(readOnly = true)
  public void loadoutChanged(@NotNull UUID member) {
    choices
        .findOpenMissionsOfOwner(member, UnitShipRelease.FINISHED_STATUSES)
        .forEach(this::changed);
  }

  /**
   * Announces a change to the circle of a mission after the commit.
   *
   * @param missionId the mission
   */
  void changed(@NotNull UUID missionId) {
    liveSync.publishAfterCommit(
        LiveSyncTopic.of(LiveSyncTopicClass.MISSION_LOADOUTS, missionId), LOADOUTS);
  }
}
