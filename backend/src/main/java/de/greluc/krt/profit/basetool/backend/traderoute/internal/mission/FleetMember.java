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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownUnit;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A mission unit in a route's fleet as the stored plan counts with it (REQ-TRADE-099).
 *
 * @param unitId the mission unit
 * @param unitName its name when the plan was stored
 * @param hangarShipId the hangar ship whose loadout the plan counts with, or {@code null} when it
 *     counts with a ship type
 * @param startingCapital the aUEC the ship starts with, or {@code null} for unlimited
 * @param reservedScu the SCU it keeps free
 * @param quantumDriveId the drive the mission manager chose, or {@code null} for the ship's own
 */
public record FleetMember(
    @NotNull UUID unitId,
    @NotNull String unitName,
    @Nullable UUID hangarShipId,
    @Nullable Long startingCapital,
    int reservedScu,
    @Nullable UUID quantumDriveId) {

  /**
   * Whether the plan's drive of this ship comes out of its loadout.
   *
   * @return {@code false} for a ship type and for a chosen drive
   */
  boolean fliesLoadoutDrive() {
    return hangarShipId != null && quantumDriveId == null;
  }

  /**
   * Takes over what a flight of the unit counts with.
   *
   * @param unit the unit as the flight keeps it
   * @param entry its ship in the flight's request
   * @return the member
   */
  @NotNull
  FleetMember flying(@NotNull FlownUnit unit, @NotNull RouteShipEntry entry) {
    return new FleetMember(
        unitId,
        unitName,
        unit.hangarShipId(),
        entry.startingCapital(),
        entry.reservedScu(),
        entry.quantumDriveId());
  }

  /**
   * Freezes the unit for a flight.
   *
   * @return the unit as the flight keeps it
   */
  @NotNull
  FlownUnit flown() {
    return new FlownUnit(unitId, hangarShipId, fliesLoadoutDrive());
  }
}
