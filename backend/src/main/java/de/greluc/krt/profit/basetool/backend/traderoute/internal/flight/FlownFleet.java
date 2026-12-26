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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;

/**
 * The units that fly a mission route.
 *
 * @param routeId the mission route
 * @param fleet the units its plan or its flight counts with
 */
public record FlownFleet(@NotNull UUID routeId, @NotNull List<FlownUnit> fleet) {

  /**
   * Names the hangar ships of the fleet.
   *
   * @return their ids
   */
  @NotNull
  public Stream<UUID> hangarShips() {
    return fleet.stream().flatMap(unit -> Stream.ofNullable(unit.hangarShipId()));
  }
}
