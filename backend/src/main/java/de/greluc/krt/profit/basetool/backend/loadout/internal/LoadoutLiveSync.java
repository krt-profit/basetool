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

import de.greluc.krt.profit.basetool.backend.hangar.api.UnitOverviewLiveSync;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.loadout.api.MissionCircleLiveSync;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Tells open pages about a change of loadouts no page of the member made, about shared loadouts and
 * about the sharing bans (REQ-LOADOUT-048): one frame to the room after the commit. A page
 * announces its own writes to its member's room.
 */
@Component
@RequiredArgsConstructor
class LoadoutLiveSync {

  private static final List<String> LOADOUTS = List.of("loadouts");
  private static final List<String> BANS = List.of("bans");
  private static final List<String> REPORTS = List.of("reports");
  private static final List<String> SHARE = List.of("share");

  private final LiveSyncPublisher publisher;
  private final UnitOverviewLiveSync overviews;
  private final MissionCircleLiveSync missions;

  /**
   * Announces that the loadouts of a member read differently, to the member's pages and to the
   * hangar room.
   *
   * @param member the member's {@code app_user.id}
   */
  void loadoutsChanged(@NotNull UUID member) {
    publisher.publishAfterCommit(
        LiveSyncTopic.of(LiveSyncTopicClass.LOADOUTS_OWN, member), LOADOUTS);
    hangarChanged(member);
  }

  /**
   * Announces to the hangar room, which administrators may hear, to the overviews of the units the
   * member's ships belong to and to the circles of the open missions that carry one that a loadout
   * of the member changed. A write of a note alone never calls it.
   *
   * @param member the member's {@code app_user.id}
   */
  void hangarChanged(@NotNull UUID member) {
    publisher.publishAfterCommit(LiveSyncTopic.of(LiveSyncTopicClass.HANGAR_OWN, member), LOADOUTS);
    overviews.shownShipsChanged(member);
    missions.loadoutChanged(member);
  }

  /**
   * Announces that a shared loadout reads differently or is no longer shared.
   *
   * @param shareId the share's id
   */
  void shareChanged(@NotNull UUID shareId) {
    publisher.publishAfterCommit(
        LiveSyncTopic.of(LiveSyncTopicClass.LOADOUT_SHARE, shareId), SHARE);
  }

  /**
   * Announces to the administrators that a report came, was closed or went, or that a reported
   * loadout reads differently.
   */
  void reportsChanged() {
    publisher.publishAfterCommit(LiveSyncTopic.global(LiveSyncTopicClass.LOADOUT_ADMIN), REPORTS);
  }

  /** Announces to the administrators that a sharing ban was set, lifted, moved or went. */
  void bansChanged() {
    publisher.publishAfterCommit(LiveSyncTopic.global(LiveSyncTopicClass.LOADOUT_ADMIN), BANS);
  }
}
