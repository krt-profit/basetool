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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.HangarLiveSync;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Tells a member's open own hangar pages, „Meine Schiffe" and the admin member hangar, that their
 * ships changed (REQ-FE-015, ADR-0260): one {@link HangarUnitLiveSync#SHIPS} frame to the member's
 * room after the commit, never for a rolled-back write. Other modules reach it as {@link
 * HangarLiveSync}.
 */
@Component
@RequiredArgsConstructor
class HangarOwnLiveSync implements HangarLiveSync {

  private final LiveSyncPublisher publisher;

  @Override
  public void shipsChanged(@NotNull UUID member) {
    publisher.publishAfterCommit(
        LiveSyncTopic.of(LiveSyncTopicClass.HANGAR_OWN, member), List.of(HangarUnitLiveSync.SHIPS));
  }
}
