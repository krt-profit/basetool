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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownUnit;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Which flights of a mission's routes a member may start and write (REQ-TRADE-137).
 *
 * @param leads whether the member may write each of them
 * @param unitIds the units the member flies
 */
record MissionFlyer(boolean leads, @NotNull @Unmodifiable Set<UUID> unitIds) {

  /** Copies the set. */
  MissionFlyer {
    unitIds = Set.copyOf(unitIds);
  }

  /**
   * Whether the member may write the flight of a fleet.
   *
   * @param fleet the units that fly it
   * @return {@code false} for a reader
   */
  boolean flies(@NotNull Collection<FlownUnit> fleet) {
    return leads || fleet.stream().map(FlownUnit::unitId).anyMatch(unitIds::contains);
  }
}
