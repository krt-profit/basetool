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

import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/** The shape every request that names a fleet must have. */
final class FleetUnits {

  private FleetUnits() {}

  /**
   * Whether no two entries name the same unit.
   *
   * @param fleet the entries, or {@code null} without any
   * @return {@code true} when each unit joins once; a missing unit is refused on its own
   */
  static boolean areDistinct(@Nullable List<MissionFleetEntry> fleet) {
    return fleet == null
        || areAllDifferent(
            fleet.stream().filter(Objects::nonNull).map(MissionFleetEntry::unitId).toList());
  }

  /**
   * Whether no id appears twice.
   *
   * @param ids the ids, or {@code null} without any
   * @return {@code true} when all present ids differ
   */
  static boolean areAllDifferent(@Nullable List<?> ids) {
    if (ids == null) {
      return true;
    }
    List<?> present = ids.stream().filter(Objects::nonNull).toList();
    return present.stream().distinct().count() == present.size();
  }
}
