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

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * An import has judged every loadout and is about to commit.
 *
 * @param equipmentVersions the equipment counter each loadout was judged at, by loadout
 */
record LoadoutsJudged(@NotNull @Unmodifiable Map<UUID, Long> equipmentVersions) {

  /**
   * Copies the counters.
   *
   * @param equipmentVersions the counters
   */
  LoadoutsJudged {
    equipmentVersions = Map.copyOf(equipmentVersions);
  }

  /**
   * Takes the counters out of the judged conditions.
   *
   * @param loadouts the conditions
   * @return the event
   */
  static @NotNull LoadoutsJudged of(@NotNull List<LoadoutCondition> loadouts) {
    return new LoadoutsJudged(
        loadouts.stream()
            .collect(
                Collectors.toUnmodifiableMap(
                    LoadoutCondition::loadoutId, LoadoutCondition::equipmentVersion)));
  }
}
