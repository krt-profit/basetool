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

package de.greluc.krt.profit.basetool.frontend.starmap.model;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the starmap page loads first (REQ-MAP-013): the star systems without their objects, the jump
 * connections between them and the limit of measuring.
 *
 * @param systems the star systems, by name
 * @param connections the jump connections
 * @param maxMeasuringPoints how many points a measurement holds at most (REQ-MAP-001)
 */
public record StarmapOverview(
    @NotNull @Unmodifiable List<SystemSummary> systems,
    @NotNull @Unmodifiable List<StarmapConnectionDto> connections,
    int maxMeasuringPoints) {

  /** Copies both lists. */
  public StarmapOverview {
    systems = List.copyOf(systems);
    connections = List.copyOf(connections);
  }

  /**
   * Leaves the objects out of the starmap.
   *
   * @param starmap the whole starmap
   * @return its overview
   */
  @NotNull
  public static StarmapOverview of(@NotNull StarmapResponse starmap) {
    return new StarmapOverview(
        starmap.systems().stream().map(SystemSummary::of).toList(),
        starmap.connections(),
        starmap.maxMeasuringPoints());
  }

  /**
   * One star system in the overview.
   *
   * @param id the star system
   * @param name its name
   * @param checksum the checksum of its objects
   * @param counts how many objects of each kind it holds
   */
  public record SystemSummary(
      @NotNull UUID id,
      @NotNull String name,
      @NotNull String checksum,
      @NotNull @Unmodifiable List<StarmapKindCountDto> counts) {

    /** Copies the counts. */
    public SystemSummary {
      counts = List.copyOf(counts);
    }

    @NotNull
    private static SystemSummary of(@NotNull StarmapSystemDto system) {
      return new SystemSummary(system.id(), system.name(), system.checksum(), system.counts());
    }
  }
}
