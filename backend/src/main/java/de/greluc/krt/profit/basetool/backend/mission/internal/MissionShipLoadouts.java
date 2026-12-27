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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionLoadoutReader;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionShipLoadout;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Reads the chosen loadouts of a mission's ships. */
@Component
@RequiredArgsConstructor
class MissionShipLoadouts implements MissionLoadoutReader {

  private final MissionLoadoutChoiceRepository choices;

  @Override
  @Transactional(readOnly = true)
  public @NotNull List<MissionShipLoadout> of(@NotNull UUID missionId) {
    return choices.findShipsOf(missionId, UnitShipRelease.FINISHED_STATUSES).stream()
        .map(row ->
            new MissionShipLoadout(
                row.unitId(),
                row.shipId(),
                row.loadoutId() == null
                    ? new LoadoutChoice.Active()
                    : new LoadoutChoice.Stored(row.loadoutId())))
        .toList();
  }
}
