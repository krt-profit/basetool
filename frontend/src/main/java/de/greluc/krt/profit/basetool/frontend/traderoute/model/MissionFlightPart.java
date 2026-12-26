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
import java.util.List;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code MissionFlightPart}: what a mission flight adds to a flight
 * (REQ-TRADE-136, REQ-TRADE-137).
 *
 * @param missionId the mission
 * @param missionRouteId the mission route that is flown
 * @param unitIds the mission unit of each ship, in the order of the ships; empty without a fleet
 * @param flies whether the member may write to the flight
 * @param manages whether the member may abandon it and write its route back
 */
@DtoMirror
public record MissionFlightPart(
    UUID missionId, UUID missionRouteId, List<UUID> unitIds, boolean flies, boolean manages) {}
