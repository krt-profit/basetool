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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownFleet;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * The fleet a mission route's plan was stored for.
 *
 * @param routeId the mission route
 * @param fleet its members
 */
record StoredFleet(@NotNull UUID routeId, @NotNull List<FleetMember> fleet) {

  /**
   * Turns the members into the units that would fly the plan.
   *
   * @return the units
   */
  @NotNull
  FlownFleet flown() {
    return new FlownFleet(routeId, fleet.stream().map(FleetMember::flown).toList());
  }
}
