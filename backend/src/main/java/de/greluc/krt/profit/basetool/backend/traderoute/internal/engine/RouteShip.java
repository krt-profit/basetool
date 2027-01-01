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
 * One ship of a route, with nothing that tells whose it is.
 *
 * @param shipTypeId its type
 * @param plannedScu the hold a route plans with, its capacity minus the reserve (REQ-TRADE-018)
 * @param startingCapital the aUEC it starts with, or {@code null} for unlimited
 * @param driveKnown whether its drive is known, so its flights have a duration
 * @param containerSizes the box sizes it takes in SCU, empty when nothing states them
 * @param packing the evidence for loading advice
 */
public record RouteShip(
    @NotNull UUID shipTypeId,
    int plannedScu,
    @Nullable Long startingCapital,
    boolean driveKnown,
    @NotNull @Unmodifiable List<Integer> containerSizes,
    @NotNull RoutePacking packing) {

  /**
   * Describes a ship without dock or grid data.
   *
   * @param shipTypeId its type
   * @param plannedScu the capacity after the reserve
   * @param startingCapital the initial aUEC, null for unlimited
   * @param driveKnown whether its drive is known
   * @param containerSizes the reported box sizes
   */
  public RouteShip(
      @NotNull UUID shipTypeId,
      int plannedScu,
      @Nullable Long startingCapital,
      boolean driveKnown,
      @NotNull List<Integer> containerSizes) {
    this(
        shipTypeId,
        plannedScu,
        startingCapital,
        driveKnown,
        containerSizes,
        new RoutePacking(RoutePacking.Hold.CURRENT, null, null, List.of()));
  }

  /** Copies the sizes. */
  public RouteShip {
    containerSizes = List.copyOf(containerSizes);
  }
}
