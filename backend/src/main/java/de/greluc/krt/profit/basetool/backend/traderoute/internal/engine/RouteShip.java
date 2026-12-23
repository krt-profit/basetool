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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One ship of a route.
 *
 * @param shipTypeId its type
 * @param hangarShipId the member's hangar ship, or {@code null} for a catalogue type
 * @param capacityScu its cargo capacity
 * @param reservedScu what it keeps free, at most its capacity
 * @param startingCapital the aUEC it starts with, or {@code null} for unlimited
 * @param quantumDriveId the drive the member chose, or {@code null} for the ship's own
 * @param driveKnown whether its drive is known, so its flights have a duration
 * @param containerSizes the box sizes it takes in SCU, empty when nothing states them
 */
public record RouteShip(
    @NotNull UUID shipTypeId,
    @Nullable UUID hangarShipId,
    int capacityScu,
    int reservedScu,
    @Nullable Long startingCapital,
    @Nullable UUID quantumDriveId,
    boolean driveKnown,
    @NotNull @Unmodifiable List<Integer> containerSizes) {

  /** Copies the sizes. */
  public RouteShip {
    containerSizes = List.copyOf(containerSizes);
  }

  /**
   * Returns the hold a route plans with (REQ-TRADE-018).
   *
   * @return the capacity minus the reserve
   */
  public int plannedScu() {
    return capacityScu - reservedScu;
  }
}
