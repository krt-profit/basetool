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

import de.greluc.krt.profit.basetool.backend.loadout.api.ChosenLoadoutObserver;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMissionDto;
import java.util.Collection;
import java.util.List;
import java.util.Set;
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

  private final MissionLoadoutChoiceRepository choices;
  private final MissionCircleRooms rooms;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull List<LoadoutMissionDto> unfinishedMissions(@NotNull Collection<UUID> loadoutIds) {
    return List.copyOf(
        choices.findUnfinishedMissions(
            loadoutIds, UnitShipRelease.FINISHED_STATUSES, Limit.of(MAX_MISSIONS)));
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull Set<UUID> chosenAmong(@NotNull Collection<UUID> loadoutIds) {
    return loadoutIds.isEmpty()
        ? Set.of()
        : Set.copyOf(choices.findChosenAmong(loadoutIds, UnitShipRelease.FINISHED_STATUSES));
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
        .forEach(rooms::changed);
    return chosen.size();
  }

  /**
   * Takes the choice of a unit back because the unit no longer carries the ship it was made for.
   * Writes the unit's pending change first: its row lock makes a choice at the same moment wait or
   * become visible here.
   *
   * @param unitId the unit
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void shipLeft(@NotNull UUID unitId) {
    choices.flush();
    choices
        .lockOf(unitId)
        .filter(choice -> choice.getLoadoutId() != null)
        .ifPresent(choice -> {
          choice.clear();
          choices.save(choice);
        });
  }
}
