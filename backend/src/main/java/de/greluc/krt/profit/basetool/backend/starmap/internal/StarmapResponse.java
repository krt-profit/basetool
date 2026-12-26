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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Everything the starmap draws and lists, the same for every member (REQ-MAP-013).
 *
 * @param systems the star systems with their objects, by name
 * @param connections one entry per jump connection between two of these systems (REQ-MAP-011)
 * @param maxMeasuringPoints how many points a measurement holds at most (REQ-MAP-001)
 */
public record StarmapResponse(
    @NotNull @Unmodifiable List<StarmapSystemDto> systems,
    @NotNull @Unmodifiable List<StarmapConnectionDto> connections,
    int maxMeasuringPoints) {

  /** Copies both lists. */
  public StarmapResponse {
    systems = List.copyOf(systems);
    connections = List.copyOf(connections);
  }
}
