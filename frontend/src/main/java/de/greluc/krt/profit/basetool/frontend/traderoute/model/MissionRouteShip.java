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

package de.greluc.krt.profit.basetool.frontend.traderoute.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.Set;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code MissionRouteShip}: a ship of a mission route's plan.
 *
 * @param shipTypeId its type
 * @param shipTypeName the name of the type
 * @param shipTypeNameDe the German name of the type, or {@code null} without one
 * @param unitId the mission unit, or {@code null} without a fleet
 * @param unitName the unit's name, or {@code null} without a fleet
 * @param aboard whether the member flies the unit
 * @param startingCapital the aUEC it starts with, or {@code null} for unlimited
 * @param reservedScu the SCU it keeps free
 * @param plannedScu the hold the plan fills
 * @param scuEstimated whether the ship's hold is an estimate
 * @param quantumDriveId the drive the manager chose, or {@code null} for the ship's own
 * @param drive the drive the plan counts with, or {@code null} when unknown or withheld
 * @param changes what became of it since the plan was stored
 */
@DtoMirror
public record MissionRouteShip(
    UUID shipTypeId,
    String shipTypeName,
    String shipTypeNameDe,
    UUID unitId,
    String unitName,
    boolean aboard,
    Long startingCapital,
    int reservedScu,
    int plannedScu,
    boolean scuEstimated,
    UUID quantumDriveId,
    RouteShipDrive drive,
    Set<String> changes) {}
