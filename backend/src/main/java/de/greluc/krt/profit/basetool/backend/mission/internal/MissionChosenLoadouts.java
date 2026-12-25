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
import de.greluc.krt.profit.basetool.backend.loadout.api.ChosenLoadoutObserver;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMissionDto;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Takes a chosen loadout back when the unit gets another ship or the loadout is deleted, so the
 * active one counts again (REQ-MISSION-040).
 */
@Component
@RequiredArgsConstructor
public class MissionChosenLoadouts implements ChosenLoadoutObserver {

  /** The mission page's section that shows the units and their ships. */
  private static final List<String> CREW = List.of("crew");

  private final MissionLoadoutChoiceRepository choices;
  private final LiveSyncPublisher liveSync;

  @Override
  @Transactional(readOnly = true)
  public @NotNull List<LoadoutMissionDto> unfinishedMissions(@NotNull Collection<UUID> loadoutIds) {
    return List.copyOf(
        choices.findUnfinishedMissions(
            loadoutIds, UnitShipRelease.FINISHED_STATUSES, Limit.of(MAX_MISSIONS)));
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public int beforeLoadoutDeleted(@NotNull UUID loadoutId) {
    List<MissionLoadoutChoice> chosen = choices.lockAllOf(loadoutId);
    if (chosen.isEmpty()) {
      return 0;
    }
    chosen.forEach(MissionLoadoutChoice::clear);
    choices.saveAllAndFlush(chosen);
    choices
        .findMissionsOfUnits(chosen.stream().map(MissionLoadoutChoice::getId).toList())
        .forEach(this::changed);
    return chosen.size();
  }

  /**
   * Takes the choice of a unit back because the unit no longer carries the ship it was made for.
   *
   * @param unitId the unit
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void shipLeft(@NotNull UUID unitId) {
    choices
        .lockOf(unitId)
        .filter(choice -> choice.getLoadoutId() != null)
        .ifPresent(choice -> {
          choice.clear();
          choices.save(choice);
        });
  }

  /**
   * Refreshes a mission's units on open pages after the commit.
   *
   * @param missionId the mission
   */
  void changed(@NotNull UUID missionId) {
    liveSync.publishAfterCommit(LiveSyncTopic.of(LiveSyncTopicClass.MISSION, missionId), CREW);
  }
}
