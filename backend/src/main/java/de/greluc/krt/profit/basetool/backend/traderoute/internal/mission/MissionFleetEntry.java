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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * A mission unit a mission manager puts into a route's fleet, with what they set for its ship.
 *
 * @param unitId the mission unit
 * @param startingCapital the aUEC its ship starts with, or {@code null} for unlimited
 * @param reservedScu the SCU it keeps free
 * @param quantumDriveId the quantum drive to plan with, or {@code null} for the ship's own
 */
public record MissionFleetEntry(
    @NotNull UUID unitId,
    @Nullable @Min(0) @Max(RouteRequestLimits.MAX_AUEC) Long startingCapital,
    @Min(0) @Max(RouteRequestLimits.MAX_HOLD_SCU) int reservedScu,
    @Nullable UUID quantumDriveId) {}
