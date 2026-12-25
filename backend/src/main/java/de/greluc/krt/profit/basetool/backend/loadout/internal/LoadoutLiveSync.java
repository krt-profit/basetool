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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Tells open pages about a change of loadouts no page of the member made and about the sharing bans
 * (REQ-LOADOUT-048): one frame to the room after the commit. A page announces its own writes.
 */
@Component
@RequiredArgsConstructor
class LoadoutLiveSync {

  private static final List<String> LOADOUTS = List.of("loadouts");
  private static final List<String> BANS = List.of("bans");

  private final LiveSyncPublisher publisher;

  /**
   * Announces that the loadouts of a member read differently.
   *
   * @param member the member's {@code app_user.id}
   */
  void loadoutsChanged(@NotNull UUID member) {
    publisher.publishAfterCommit(
        LiveSyncTopic.of(LiveSyncTopicClass.LOADOUTS_OWN, member), LOADOUTS);
  }

  /** Announces to the administrators that a sharing ban was set or lifted. */
  void bansChanged() {
    publisher.publishAfterCommit(LiveSyncTopic.global(LiveSyncTopicClass.LOADOUT_ADMIN), BANS);
  }
}
