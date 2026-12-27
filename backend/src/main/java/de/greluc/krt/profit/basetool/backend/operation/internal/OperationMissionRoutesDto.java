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

package de.greluc.krt.profit.basetool.backend.operation.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.MissionRouteOverview;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * The trade routes of one mission of an operation, for reading only (REQ-TRADE-104).
 *
 * @param missionId the mission
 * @param missionName its name
 * @param routes its routes in the mission's order, at least one
 */
public record OperationMissionRoutesDto(
    @NotNull UUID missionId,
    @NotNull String missionName,
    @NotNull List<MissionRouteOverview> routes) {}
