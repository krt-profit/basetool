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

import de.greluc.krt.profit.basetool.backend.inventory.api.MissionEarmarkLoss;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Refreshes the section of each mission page that shows the stock earmarked to the mission, after
 * the Lager removed earmarked rows (REQ-PATCH-012).
 */
@Component
@RequiredArgsConstructor
class MissionEarmarkLossRefresh implements MissionEarmarkLoss {

  /** The mission page's section that shows the stock earmarked to the mission. */
  private static final String FINANCE_SECTION = "finance";

  private final LiveSyncPublisher liveSync;

  @Override
  public void earmarksRemoved(@NotNull Collection<UUID> missionIds) {
    missionIds.forEach(id ->
        liveSync.publishAfterCommit(
            LiveSyncTopic.of(LiveSyncTopicClass.MISSION, id), List.of(FINANCE_SECTION)));
  }
}
