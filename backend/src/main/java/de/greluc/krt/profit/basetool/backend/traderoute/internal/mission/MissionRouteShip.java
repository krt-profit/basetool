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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A ship the stored plan of a mission route counts with, in the order of the plan's ships.
 *
 * @param shipTypeId its type
 * @param shipTypeName the name of the type, or {@code null} when the catalogue has it no more
 * @param shipTypeNameDe the German name of the type, or {@code null} without one
 * @param unitId the mission unit it belongs to, or {@code null} while no fleet is selected
 * @param unitName the unit's name, or {@code null} while no fleet is selected
 * @param aboard whether the caller owns the ship or belongs to the unit's crew
 * @param startingCapital the aUEC it starts with, or {@code null} for unlimited
 * @param reservedScu the SCU it keeps free
 * @param plannedScu the hold the plan fills
 * @param scuEstimated whether the ship's hold is an estimate, which every reader learns
 * @param quantumDriveId the drive the mission manager chose, or {@code null} for the ship's own
 * @param drive the drive the plan counts with, or {@code null} when it is unknown or comes out of a
 *     loadout the caller may not see (REQ-TRADE-104)
 * @param changes what became of it since the plan was stored, empty without a change
 */
public record MissionRouteShip(
    @NotNull UUID shipTypeId,
    @Nullable String shipTypeName,
    @Nullable String shipTypeNameDe,
    @Nullable UUID unitId,
    @Nullable String unitName,
    boolean aboard,
    @Nullable Long startingCapital,
    int reservedScu,
    int plannedScu,
    boolean scuEstimated,
    @Nullable UUID quantumDriveId,
    @Nullable RouteShipDrive drive,
    @NotNull @Unmodifiable Set<FleetChange> changes) {

  /** Copies the set. */
  public MissionRouteShip {
    changes = Set.copyOf(changes);
  }
}
